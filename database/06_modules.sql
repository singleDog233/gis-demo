BEGIN;
-- 新模块采用独立表；不覆盖已有测点、样本、告警及操作凭证。
ALTER TABLE water_ref.monitoring_point ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
ALTER TABLE water_ref.pipe_segment ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;

-- 账号密码仅存 PBKDF2 哈希，zone_ids 为空数组表示全市范围。
CREATE TABLE IF NOT EXISTS water_ops.app_user (
  username text PRIMARY KEY, -- 登录名。
  display_name text NOT NULL, -- 中文显示名。
  password_hash text NOT NULL, -- 含盐和迭代次数的密码哈希。
  role text NOT NULL CHECK(role IN ('admin','operator','viewer')), -- 管理、操作、只读。
  zone_ids jsonb NOT NULL DEFAULT '[]', -- 授权分区编号数组。
  enabled boolean NOT NULL DEFAULT true, -- 是否允许登录。
  created_at timestamptz NOT NULL DEFAULT now() -- 创建时刻。
);
CREATE TABLE IF NOT EXISTS water_ops.app_session (
  token_hash text PRIMARY KEY, -- 只保存随机会话令牌的 SHA256。
  username text NOT NULL REFERENCES water_ops.app_user(username), -- 登录账号。
  expires_at timestamptz NOT NULL, -- 会话过期时刻。
  created_at timestamptz NOT NULL DEFAULT now() -- 登录时刻。
);
CREATE INDEX IF NOT EXISTS app_session_expiry ON water_ops.app_session(expires_at);

-- 扩展台账使用有类型标识的 JSON 文档；字段由服务层按类型校验，统一版本并发控制。
CREATE TABLE IF NOT EXISTS water_ops.module_record (
  kind text NOT NULL CHECK(kind IN ('device','station','tag','layer','model','workorder')), -- 台账类型。
  id text NOT NULL, -- 业务编号。
  zone_id text REFERENCES water_ref.zone(zone_id), -- 所属分区；公共图层可为空。
  data jsonb NOT NULL CHECK(jsonb_typeof(data)='object'), -- 经服务校验的台账字段。
  version bigint NOT NULL DEFAULT 0, -- 乐观锁版本。
  updated_at timestamptz NOT NULL DEFAULT now(), -- 最近修改时刻。
  PRIMARY KEY(kind,id)
);
CREATE TABLE IF NOT EXISTS water_ops.alarm_rule (
  id text PRIMARY KEY, -- 规则编号。
  point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id), -- 规则绑定测点。
  type text NOT NULL CHECK(type IN ('low','high','offline')), -- 低压、高压或缺测。
  threshold double precision NOT NULL CHECK(threshold>=0), -- 压力阈值 MPa；缺测规则为秒。
  recovery double precision NOT NULL CHECK(recovery>=0), -- 恢复压力 MPa；缺测规则恢复使用有效样本。
  duration_seconds integer NOT NULL CHECK(duration_seconds BETWEEN 0 AND 3600), -- 压力持续时间。
  enabled boolean NOT NULL DEFAULT true, -- 是否参与规则计算。
  version bigint NOT NULL DEFAULT 0, -- 规则并发版本。
  CHECK((type='low' AND recovery>threshold) OR (type='high' AND recovery<threshold) OR (type='offline' AND threshold>=60))
);
CREATE TABLE IF NOT EXISTS water_ops.rule_state (
  rule_id text PRIMARY KEY REFERENCES water_ops.alarm_rule(id), -- 每条规则串行维护一份状态。
  alarm_id text REFERENCES water_ops.alarm_event(alarm_id), -- 当前信号事件，恢复后清空。
  evaluated_at timestamptz NOT NULL, -- 最近计算的业务截止时刻，禁止时钟倒退。
  evidence jsonb NOT NULL DEFAULT '{}' -- 最近计算证据。
);
CREATE TABLE IF NOT EXISTS water_ops.scada_sample (
  source text NOT NULL, -- 来源系统。
  event_id text NOT NULL, -- 来源事件编号，联合幂等键。
  tag_id text NOT NULL, -- module_record 中的 tag 编号。
  value double precision NOT NULL, -- 标签原单位数值。
  quality text NOT NULL CHECK(quality IN ('GOOD','BAD')), -- 质量标志。
  sampled_at timestamptz NOT NULL, -- 现场采样时刻。
  received_at timestamptz NOT NULL DEFAULT now(), -- 平台接收时刻。
  PRIMARY KEY(source,event_id)
);
CREATE INDEX IF NOT EXISTS scada_tag_time ON water_ops.scada_sample(tag_id,sampled_at DESC);
CREATE TABLE IF NOT EXISTS water_ops.model_task (
  id text PRIMARY KEY, -- 计算任务编号。
  model_id text NOT NULL, -- 模型业务编号。
  zone_id text NOT NULL REFERENCES water_ref.zone(zone_id), -- 所属分区。
  status text NOT NULL CHECK(status IN ('running','completed','failed')), -- 任务状态。
  input jsonb NOT NULL, -- 不可变模型和工况快照。
  result jsonb, -- 节点压力、管段流量和实测偏差。
  error text, -- 计算失败原因。
  created_by text NOT NULL, -- 提交账号。
  created_at timestamptz NOT NULL DEFAULT now(), -- 提交时刻。
  completed_at timestamptz -- 完成或失败时刻。
);
CREATE TABLE IF NOT EXISTS water_ops.module_audit (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, -- 审计编号。
  actor text NOT NULL, -- 已认证操作者。
  action text NOT NULL, -- 业务动作。
  target text NOT NULL, -- 对象编号，不存密码或令牌。
  detail jsonb NOT NULL DEFAULT '{}', -- 变更说明。
  operated_at timestamptz NOT NULL DEFAULT now() -- 记录时刻。
);
CREATE TABLE IF NOT EXISTS water_ops.notification (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, -- 站内通知编号。
  alarm_id text NOT NULL REFERENCES water_ops.alarm_event(alarm_id), -- 关联告警。
  zone_id text NOT NULL REFERENCES water_ref.zone(zone_id), -- 可见分区。
  message text NOT NULL, -- 通知内容。
  created_at timestamptz NOT NULL DEFAULT now(), -- 创建时刻。
  UNIQUE(alarm_id)
);
CREATE TABLE IF NOT EXISTS water_ops.notification_read (
  notification_id bigint NOT NULL REFERENCES water_ops.notification(id), -- 通知编号。
  actor text NOT NULL, -- 当前阅读者。
  read_at timestamptz NOT NULL DEFAULT now(), -- 确认阅读时刻。
  PRIMARY KEY(notification_id,actor)
);

-- 专用封装只执行既定清洗函数。SECURITY DEFINER 不接受 SQL 文本或对象名。
CREATE OR REPLACE FUNCTION water_ops.process_ingest(at_time timestamptz) RETURNS void
LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog,public AS $$
  SELECT water_ops.refresh_warehouse(at_time);
$$;
REVOKE ALL ON FUNCTION water_ops.process_ingest(timestamptz) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION water_ops.refresh_warehouse(timestamptz) FROM PUBLIC;
-- 规则引擎通过固定函数更新信号，沿用原有人工处置接口的列级写限制。
CREATE OR REPLACE FUNCTION water_ops.rule_signal(event_id text, recovered_time timestamptz) RETURNS void
LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog,public AS $$
  UPDATE water_ops.alarm_event SET signal_state='recovered',recovered_at=recovered_time,version=version+1
  WHERE alarm_id=event_id AND signal_state='active'
    AND EXISTS(SELECT 1 FROM water_ops.rule_state s WHERE s.alarm_id=event_id);
$$;
REVOKE ALL ON FUNCTION water_ops.rule_signal(text,timestamptz) FROM PUBLIC;
GRANT USAGE ON SCHEMA water_ods,water_dws TO water_api;
GRANT SELECT,INSERT ON water_ods.iot_message TO water_api;
GRANT SELECT ON water_dws.pressure_hourly,water_ops.refresh_run TO water_api;
GRANT UPDATE(name,zone_id,location,enabled,expected_interval_seconds,freshness_seconds,low_limit_mpa,high_limit_mpa,version) ON water_ref.monitoring_point TO water_api;
GRANT UPDATE(diameter_mm,material,version) ON water_ref.pipe_segment TO water_api;
GRANT INSERT ON water_ref.monitoring_point,water_ref.pipe_segment TO water_api;
GRANT INSERT,UPDATE ON water_ref.device_binding TO water_api;
GRANT SELECT,INSERT,UPDATE,DELETE ON water_ops.app_user,water_ops.app_session TO water_api;
GRANT SELECT,INSERT,UPDATE ON water_ops.module_record,water_ops.alarm_rule,water_ops.rule_state,water_ops.scada_sample,water_ops.model_task TO water_api;
GRANT SELECT,INSERT ON water_ops.module_audit,water_ops.notification,water_ops.notification_read TO water_api;
GRANT USAGE ON SEQUENCE water_ops.module_audit_id_seq,water_ops.notification_id_seq TO water_api;
GRANT INSERT ON water_ops.alarm_event TO water_api;
GRANT SELECT ON water_ops.alarm_action TO water_api;
GRANT EXECUTE ON FUNCTION water_ops.process_ingest(timestamptz),water_ops.rule_signal(text,timestamptz) TO water_api;

-- 从现有绑定派生设备台账，不改动历史归属。
INSERT INTO water_ops.module_record(kind,id,zone_id,data)
SELECT 'device',b.device_id,p.zone_id,jsonb_build_object('name',p.name||'压力传感器','pointId',p.point_id,'source',b.source,'protocol','HTTP','enabled',true)
FROM water_ref.device_binding b JOIN water_ref.monitoring_point p USING(point_id)
WHERE b.valid_to IS NULL ON CONFLICT DO NOTHING;
INSERT INTO water_ops.alarm_rule(id,point_id,type,threshold,recovery,duration_seconds)
SELECT 'LOW-'||point_id,point_id,'low',low_limit_mpa,low_limit_mpa+0.02,120 FROM water_ref.monitoring_point
ON CONFLICT DO NOTHING;
INSERT INTO water_ops.alarm_rule(id,point_id,type,threshold,recovery,duration_seconds)
SELECT 'HIGH-'||point_id,point_id,'high',high_limit_mpa,high_limit_mpa-0.03,60 FROM water_ref.monitoring_point
ON CONFLICT DO NOTHING;
INSERT INTO water_ops.alarm_rule(id,point_id,type,threshold,recovery,duration_seconds)
SELECT 'OFF-'||point_id,point_id,'offline',freshness_seconds,0,0 FROM water_ref.monitoring_point
ON CONFLICT DO NOTHING;
-- SCADA 为虚构站点，仅提供只读遥测；不生成设备控制接口。
INSERT INTO water_ops.module_record(kind,id,zone_id,data)
SELECT 'station','ST-'||zone_id,zone_id,jsonb_build_object('name',name||'演示泵站','adapter','http-readonly','enabled',true)
FROM water_ref.zone ON CONFLICT DO NOTHING;
INSERT INTO water_ops.module_record(kind,id,zone_id,data)
SELECT 'tag','TAG-'||zone_id,zone_id,jsonb_build_object('name','出口压力','stationId','ST-'||zone_id,'unit','MPa','pointId',(SELECT min(point_id) FROM water_ref.monitoring_point p WHERE p.zone_id=z.zone_id),'enabled',true)
FROM water_ref.zone z ON CONFLICT DO NOTHING;
INSERT INTO water_ops.scada_sample(source,event_id,tag_id,value,quality,sampled_at,received_at)
SELECT 'demo-scada','seed-'||zone_id,'TAG-'||zone_id,0.32,'GOOD','2026-12-01T02:42:00Z','2026-12-01T02:42:00Z'
FROM water_ref.zone ON CONFLICT DO NOTHING;
INSERT INTO water_ops.module_record(kind,id,data) VALUES
('layer','pipes',jsonb_build_object('name','供水管网','service','local','typeName','pipes','url','','enabled',true)),
('layer','zones',jsonb_build_object('name','供水分区','service','local','typeName','zones','url','','enabled',true)),
('layer','points',jsonb_build_object('name','压力测点','service','local','typeName','points','url','','enabled',true))
ON CONFLICT DO NOTHING;
-- 按每个演示分区的真实几何端点构造树状模型；需水与高程是假设参数。
INSERT INTO water_ops.module_record(kind,id,zone_id,data)
SELECT 'model','MODEL-'||z.zone_id,z.zone_id,jsonb_build_object('name',z.name||'简化树状模型','supplyHead',50,
'nodes',(SELECT jsonb_agg(jsonb_build_object('id',p.point_id,'elevation',0,'demandLps',1,'reservoir',p.point_id=(SELECT min(point_id) FROM water_ref.monitoring_point WHERE zone_id=z.zone_id)) ORDER BY p.point_id) FROM water_ref.monitoring_point p WHERE p.zone_id=z.zone_id),
'links',(SELECT jsonb_agg(jsonb_build_object('id',s.pipe_id,'from',(SELECT p.point_id FROM water_ref.monitoring_point p WHERE ST_DWithin(p.location,ST_StartPoint(s.geometry),0.00001) ORDER BY ST_Distance(p.location,ST_StartPoint(s.geometry)) LIMIT 1),'to',(SELECT p.point_id FROM water_ref.monitoring_point p WHERE ST_DWithin(p.location,ST_EndPoint(s.geometry),0.00001) ORDER BY ST_Distance(p.location,ST_EndPoint(s.geometry)) LIMIT 1),'length',ST_Length(s.geometry::geography),'diameter',s.diameter_mm,'roughness',120) ORDER BY s.pipe_id) FROM water_ref.pipe_segment s WHERE s.zone_id=z.zone_id))
FROM water_ref.zone z ON CONFLICT DO NOTHING;
INSERT INTO water_ops.schema_version(version,description) VALUES(6,'Operational modules, identity, ingestion, rules, SCADA, GIS and hydraulic tasks') ON CONFLICT DO NOTHING;
COMMIT;
