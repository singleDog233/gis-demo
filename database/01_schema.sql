CREATE EXTENSION IF NOT EXISTS postgis;
CREATE SCHEMA IF NOT EXISTS water_ref;
CREATE SCHEMA IF NOT EXISTS water_ods;
CREATE SCHEMA IF NOT EXISTS water_dwd;
CREATE SCHEMA IF NOT EXISTS water_dws;
CREATE SCHEMA IF NOT EXISTS water_ads;
CREATE SCHEMA IF NOT EXISTS water_ops;

-- 数据库迁移版本记录。
CREATE TABLE IF NOT EXISTS water_ops.schema_version (
    -- 迁移版本号。
    version integer PRIMARY KEY,
    -- 迁移内容说明。
    description text NOT NULL,
    -- 迁移执行时间，带时区。
    applied_at timestamptz NOT NULL DEFAULT now()
);
-- 供水分区基础资料，边界采用 WGS84。
CREATE TABLE IF NOT EXISTS water_ref.zone (
    -- 供水分区编号。
    zone_id text PRIMARY KEY,
    -- 业务展示名称。
    name text NOT NULL,
    -- 分区多边形，WGS84 经纬度。
    boundary public.geometry(Polygon, 4326)
);
-- 测点位置、采样要求及压力阈值配置。
CREATE TABLE IF NOT EXISTS water_ref.monitoring_point (
    -- 监测点业务编号。
    point_id text PRIMARY KEY,
    -- 业务展示名称。
    name text NOT NULL,
    -- 供水分区编号。
    zone_id text NOT NULL REFERENCES water_ref.zone(zone_id),
    -- 测点位置，WGS84 经纬度。
    location public.geometry(Point, 4326) NOT NULL,
    -- 是否启用，停用测点不参与状态查询。
    enabled boolean NOT NULL DEFAULT true,
    -- 预期采样间隔，单位秒。
    expected_interval_seconds integer NOT NULL DEFAULT 300 CHECK (expected_interval_seconds > 0),
    -- 数据新鲜度窗口，单位秒，超时按缺测处理。
    freshness_seconds integer NOT NULL DEFAULT 900 CHECK (freshness_seconds > 0),
    -- 允许的最小物理压力，单位 MPa。
    min_pressure_mpa numeric NOT NULL DEFAULT -0.1,
    -- 允许的最大物理压力，单位 MPa。
    max_pressure_mpa numeric NOT NULL DEFAULT 2.0,
    -- 低压告警阈值，单位 MPa。
    low_limit_mpa numeric NOT NULL DEFAULT 0.18,
    -- 高压告警阈值，单位 MPa。
    high_limit_mpa numeric NOT NULL DEFAULT 0.60,
    CHECK (min_pressure_mpa < low_limit_mpa AND low_limit_mpa < high_limit_mpa AND high_limit_mpa < max_pressure_mpa)
);
CREATE INDEX IF NOT EXISTS monitoring_point_location_idx ON water_ref.monitoring_point USING gist(location);
-- IoT 设备与测点的有效期映射，按采样时刻匹配。
CREATE TABLE IF NOT EXISTS water_ref.device_binding (
    -- 采集来源标识，与事件或设备编号联合区分数据。
    source text NOT NULL,
    -- IoT 设备编号。
    device_id text NOT NULL,
    -- 监测点业务编号。
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    -- 绑定生效时刻，包含该时刻。
    valid_from timestamptz NOT NULL,
    -- 绑定失效时刻，不含该时刻；NULL 表示持续有效。
    valid_to timestamptz,
    PRIMARY KEY (source, device_id, valid_from),
    CHECK (valid_to IS NULL OR valid_to > valid_from)
);
-- 管段属性和 WGS84 线几何。
CREATE TABLE IF NOT EXISTS water_ref.pipe_segment (
    -- 管段业务编号。
    pipe_id text PRIMARY KEY,
    -- 供水分区编号。
    zone_id text REFERENCES water_ref.zone(zone_id),
    -- 管道口径，单位毫米。
    diameter_mm integer NOT NULL CHECK (diameter_mm > 0),
    -- 管材名称。
    material text,
    -- 管线几何，WGS84 经纬度。
    geometry public.geometry(LineString, 4326) NOT NULL
);
CREATE INDEX IF NOT EXISTS pipe_segment_geometry_idx ON water_ref.pipe_segment USING gist(geometry);
-- IoT 原始报文，按来源与事件编号幂等接收。
CREATE TABLE IF NOT EXISTS water_ods.iot_message (
    -- 采集来源标识，与事件或设备编号联合区分数据。
    source text NOT NULL,
    -- 来源系统中的事件编号，用于幂等处理。
    event_id text NOT NULL,
    -- 平台接收时刻，带时区。
    received_at timestamptz NOT NULL DEFAULT now(),
    -- 完整原始报文，JSON 对象。
    payload jsonb NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    -- 清洗进度：待处理、已处理、无效或等待设备映射。
    processing_status text NOT NULL DEFAULT 'pending' CHECK (processing_status IN ('pending','processed','invalid','waiting_mapping')),
    -- 校验或映射失败原因；无异常时可为空。
    error_reason text,
    -- 最近处理时刻；尚未处理时为空。
    processed_at timestamptz,
    PRIMARY KEY (source, event_id)
);
CREATE INDEX IF NOT EXISTS iot_message_pending_idx ON water_ods.iot_message(received_at) WHERE processing_status IN ('pending','waiting_mapping');
-- 标准压力明细，保留原始值、单位和质量标识。
CREATE TABLE IF NOT EXISTS water_dwd.pressure_sample (
    -- 采集来源标识，与事件或设备编号联合区分数据。
    source text NOT NULL,
    -- 来源系统中的事件编号，用于幂等处理。
    event_id text NOT NULL,
    -- 监测点业务编号。
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    -- 供水分区编号。
    zone_id text NOT NULL REFERENCES water_ref.zone(zone_id),
    -- 设备采样时刻，带时区。
    sampled_at timestamptz NOT NULL,
    -- 平台接收时刻，带时区。
    received_at timestamptz NOT NULL,
    -- 标准化压力，单位 MPa。
    pressure_mpa numeric NOT NULL,
    -- 设备上报的原始数值。
    original_value numeric NOT NULL,
    -- 原始单位，清洗时支持 MPa、kPa、bar。
    original_unit text NOT NULL,
    -- 数据质量标识，GOOD 有效、BAD 无效。
    quality text NOT NULL CHECK (quality IN ('GOOD','BAD')),
    PRIMARY KEY (source, event_id),
    FOREIGN KEY (source, event_id) REFERENCES water_ods.iot_message(source, event_id)
);
CREATE INDEX IF NOT EXISTS pressure_sample_point_time_idx ON water_dwd.pressure_sample(point_id, sampled_at DESC);
CREATE INDEX IF NOT EXISTS pressure_sample_zone_time_idx ON water_dwd.pressure_sample(zone_id, sampled_at DESC);
-- 按测点、分区和 UTC 整点汇总的有效压力指标。
CREATE TABLE IF NOT EXISTS water_dws.pressure_hourly (
    -- 监测点业务编号。
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    -- 供水分区编号。
    zone_id text NOT NULL REFERENCES water_ref.zone(zone_id),
    -- UTC 小时桶的起始时刻。
    bucket_at timestamptz NOT NULL,
    -- 小时内有效压力最小值，单位 MPa。
    min_mpa numeric NOT NULL,
    -- 小时内有效压力最大值，单位 MPa。
    max_mpa numeric NOT NULL,
    -- 小时内有效压力平均值，单位 MPa。
    avg_mpa numeric NOT NULL,
    -- 有效样本数量。
    valid_samples bigint NOT NULL,
    -- 低于配置下限的有效样本数量。
    low_samples bigint NOT NULL,
    -- 高于配置上限的有效样本数量。
    high_samples bigint NOT NULL,
    PRIMARY KEY (point_id, zone_id, bucket_at)
);
-- 设备告警信号与人工处置进度，分别维护。
CREATE TABLE IF NOT EXISTS water_ops.alarm_event (
    -- 告警业务编号。
    alarm_id text PRIMARY KEY,
    -- 监测点业务编号。
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    -- 告警类型，例如 low、high、offline。
    alarm_type text NOT NULL,
    -- 严重级别，critical 或 warning。
    severity text NOT NULL CHECK (severity IN ('critical','warning')),
    -- 设备信号状态，active 异常、recovered 已恢复。
    signal_state text NOT NULL CHECK (signal_state IN ('active','recovered')),
    -- 人工处置进度，独立于设备信号状态。
    workflow text NOT NULL CHECK (workflow IN ('pending','acknowledged','processing','closed')),
    -- 告警开始时刻。
    started_at timestamptz NOT NULL,
    -- 信号恢复时刻；未恢复时为空。
    recovered_at timestamptz,
    -- 触发压力，单位 MPa；缺测告警可为空。
    trigger_mpa numeric,
    -- 触发告警时的规则快照，保留当时阈值。
    rule_snapshot jsonb NOT NULL,
    -- 人工处置负责人，默认未指派。
    owner text NOT NULL DEFAULT '未指派',
    -- 人工处置说明。
    note text NOT NULL DEFAULT '',
    CHECK (workflow <> 'closed' OR signal_state = 'recovered')
);
-- 每次数仓刷新结果和报文处理计数。
CREATE TABLE IF NOT EXISTS water_ops.refresh_run (
    -- 刷新记录自增编号。
    run_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- 本次刷新采用的业务截止时刻。
    as_of timestamptz NOT NULL,
    -- 本次刷新记录写入时刻。
    completed_at timestamptz NOT NULL DEFAULT now(),
    -- 本次成功接收的有效格式报文数量。
    accepted_messages integer NOT NULL,
    -- 本次被判定无效的报文数量。
    rejected_messages integer NOT NULL,
    -- 本次等待设备绑定映射的报文数量。
    waiting_messages integer NOT NULL
);
-- 安全解析带时区的 ISO 时间，缺失或格式错误返回 NULL，避免整批刷新失败。
CREATE OR REPLACE FUNCTION water_ops.safe_timestamp(value text) RETURNS timestamptz
LANGUAGE plpgsql AS $$
BEGIN
    IF value IS NULL OR value !~ '^\d{4}-\d{2}-\d{2}T.*(Z|[+-]\d{2}:\d{2})$' THEN RETURN NULL; END IF;
    RETURN value::timestamptz;
EXCEPTION WHEN OTHERS THEN RETURN NULL;
END;
$$;
-- 安全解析十进制数值，拒绝非法字符串并返回 NULL。
CREATE OR REPLACE FUNCTION water_ops.safe_numeric(value text) RETURNS numeric
LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    IF value IS NULL OR value !~ '^-?\d+(\.\d+)?$' THEN RETURN NULL; END IF;
    RETURN value::numeric;
EXCEPTION WHEN OTHERS THEN RETURN NULL;
END;
$$;

-- 串行清洗待处理报文、换算单位并重建小时汇总，p_as_of 限定汇总的业务截止时刻。
CREATE OR REPLACE FUNCTION water_ops.refresh_warehouse(p_as_of timestamptz DEFAULT now()) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    -- 当前正在清洗的 ODS 原始报文。
    message record;
    -- 采样时刻唯一有效的设备到测点映射。
    binding record;
    -- 有效绑定数量，必须恰好为一。
    binding_count integer;
    -- 已校验的采样时刻，带时区。
    sample_time timestamptz;
    -- 报文中的原始压力数值。
    original numeric;
    -- 单位换算后的 MPa 压力。
    pressure numeric;
    -- 报文声明的原始压力单位。
    source_unit text;
    -- 本轮成功清洗的报文数。
    accepted integer := 0;
    -- 本轮被判为无效的报文数。
    rejected integer := 0;
    -- 本轮等待设备绑定修正的报文数。
    waiting integer := 0;
BEGIN
    PERFORM pg_advisory_xact_lock(20261201);
    FOR message IN SELECT * FROM water_ods.iot_message WHERE processing_status IN ('pending','waiting_mapping') ORDER BY received_at, source, event_id FOR UPDATE LOOP
        sample_time := water_ops.safe_timestamp(message.payload->>'sampledAt');
        original := water_ops.safe_numeric(message.payload->>'value');
        source_unit := message.payload->>'unit';
        pressure := CASE source_unit WHEN 'MPa' THEN original WHEN 'kPa' THEN original / 1000 WHEN 'bar' THEN original / 10 ELSE NULL END;
        IF sample_time IS NULL OR original IS NULL OR pressure IS NULL OR coalesce(message.payload->>'metric','') <> 'pressure' OR coalesce(message.payload->>'quality','') NOT IN ('GOOD','BAD') OR nullif(message.payload->>'deviceId','') IS NULL OR sample_time > message.received_at + interval '5 minutes' THEN
            UPDATE water_ods.iot_message SET processing_status='invalid', error_reason='Invalid timestamp, metric, unit, value, quality or device identifier', processed_at=now() WHERE source=message.source AND event_id=message.event_id;
            rejected := rejected + 1;
            CONTINUE;
        END IF;
        SELECT count(*) INTO binding_count FROM water_ref.device_binding WHERE source=message.source AND device_id=message.payload->>'deviceId' AND valid_from<=sample_time AND (valid_to IS NULL OR valid_to>sample_time);
        IF binding_count <> 1 THEN
            UPDATE water_ods.iot_message SET processing_status='waiting_mapping', error_reason='Expected one effective device binding; found ' || binding_count, processed_at=now() WHERE source=message.source AND event_id=message.event_id;
            waiting := waiting + 1;
            CONTINUE;
        END IF;
        SELECT point.* INTO binding FROM water_ref.monitoring_point point JOIN water_ref.device_binding device ON point.point_id=device.point_id WHERE device.source=message.source AND device.device_id=message.payload->>'deviceId' AND device.valid_from<=sample_time AND (device.valid_to IS NULL OR device.valid_to>sample_time);
        INSERT INTO water_dwd.pressure_sample(source,event_id,point_id,zone_id,sampled_at,received_at,pressure_mpa,original_value,original_unit,quality)
        VALUES(message.source,message.event_id,binding.point_id,binding.zone_id,sample_time,message.received_at,pressure,original,source_unit,CASE WHEN message.payload->>'quality'='GOOD' AND pressure BETWEEN binding.min_pressure_mpa AND binding.max_pressure_mpa THEN 'GOOD' ELSE 'BAD' END)
        ON CONFLICT (source,event_id) DO NOTHING;
        UPDATE water_ods.iot_message SET processing_status='processed', error_reason=NULL, processed_at=now() WHERE source=message.source AND event_id=message.event_id;
        accepted := accepted + 1;
    END LOOP;
    DELETE FROM water_dws.pressure_hourly;
    INSERT INTO water_dws.pressure_hourly(point_id,zone_id,bucket_at,min_mpa,max_mpa,avg_mpa,valid_samples,low_samples,high_samples)
    SELECT sample.point_id,sample.zone_id,date_trunc('hour',sample.sampled_at AT TIME ZONE 'UTC') AT TIME ZONE 'UTC',min(sample.pressure_mpa),max(sample.pressure_mpa),avg(sample.pressure_mpa),count(*),count(*) FILTER (WHERE sample.pressure_mpa<point.low_limit_mpa),count(*) FILTER (WHERE sample.pressure_mpa>point.high_limit_mpa)
    FROM water_dwd.pressure_sample sample JOIN water_ref.monitoring_point point USING(point_id)
    WHERE sample.quality='GOOD' AND sample.sampled_at<=p_as_of AND sample.received_at<=p_as_of
    GROUP BY sample.point_id,sample.zone_id,date_trunc('hour',sample.sampled_at AT TIME ZONE 'UTC') AT TIME ZONE 'UTC';
    INSERT INTO water_ops.refresh_run(as_of,accepted_messages,rejected_messages,waiting_messages) VALUES(p_as_of,accepted,rejected,waiting);
END;
$$;

-- 按业务时刻查询最新有效压力，区分缺测、质量无效、低压、高压和正常。
CREATE OR REPLACE FUNCTION water_ads.point_status(p_as_of timestamptz DEFAULT now())
RETURNS TABLE(point_id text,zone_id text,name text,pressure_mpa numeric,sampled_at timestamptz,received_at timestamptz,data_status text)
LANGUAGE sql STABLE AS $$
    SELECT point.point_id,point.zone_id,point.name,
        CASE WHEN latest_good.sampled_at>=p_as_of-make_interval(secs=>point.freshness_seconds) AND latest_any.quality='GOOD' THEN latest_good.pressure_mpa END,
        latest_good.sampled_at,latest_any.received_at,
        CASE WHEN latest_good.sampled_at IS NULL OR latest_good.sampled_at<p_as_of-make_interval(secs=>point.freshness_seconds) THEN 'offline'
             WHEN latest_any.quality<>'GOOD' THEN 'invalid'
             WHEN latest_good.pressure_mpa<point.low_limit_mpa THEN 'low'
             WHEN latest_good.pressure_mpa>point.high_limit_mpa THEN 'high'
             ELSE 'normal' END
    FROM water_ref.monitoring_point point
    LEFT JOIN LATERAL (SELECT sample.* FROM water_dwd.pressure_sample sample WHERE sample.point_id=point.point_id AND sample.quality='GOOD' AND sample.sampled_at<=p_as_of AND sample.received_at<=p_as_of ORDER BY sample.sampled_at DESC,sample.received_at DESC,sample.source,sample.event_id DESC LIMIT 1) latest_good ON true
    LEFT JOIN LATERAL (SELECT sample.* FROM water_dwd.pressure_sample sample WHERE sample.point_id=point.point_id AND sample.sampled_at<=p_as_of AND sample.received_at<=p_as_of ORDER BY sample.sampled_at DESC,sample.received_at DESC,sample.source,sample.event_id DESC LIMIT 1) latest_any ON true
    WHERE point.enabled;
$$;
-- 汇总各分区测点状态、新鲜度及当前未关闭告警；压力状态按 p_as_of 计算。
CREATE OR REPLACE FUNCTION water_ads.dashboard(p_as_of timestamptz DEFAULT now())
RETURNS TABLE(zone_id text,zone_name text,total_points bigint,fresh_points bigint,normal_points bigint,low_points bigint,high_points bigint,offline_points bigint,invalid_points bigint,fresh_rate numeric,pending_alarms bigint,calculated_at timestamptz)
LANGUAGE sql STABLE AS $$
    SELECT zone.zone_id,zone.name,count(status.point_id),count(status.point_id) FILTER (WHERE status.data_status IN ('normal','low','high')),count(status.point_id) FILTER (WHERE status.data_status='normal'),count(status.point_id) FILTER (WHERE status.data_status='low'),count(status.point_id) FILTER (WHERE status.data_status='high'),count(status.point_id) FILTER (WHERE status.data_status='offline'),count(status.point_id) FILTER (WHERE status.data_status='invalid'),coalesce(round(100.0*count(status.point_id) FILTER (WHERE status.data_status IN ('normal','low','high'))/nullif(count(status.point_id),0),1),0),
        (SELECT count(*) FROM water_ops.alarm_event alarm JOIN water_ref.monitoring_point point ON alarm.point_id=point.point_id WHERE point.zone_id=zone.zone_id AND point.enabled AND alarm.workflow<>'closed' AND alarm.started_at<=p_as_of),p_as_of
    FROM water_ref.zone zone LEFT JOIN water_ads.point_status(p_as_of) status ON status.zone_id=zone.zone_id GROUP BY zone.zone_id,zone.name;
$$;
CREATE OR REPLACE VIEW water_ads.v_point_status AS SELECT * FROM water_ads.point_status(now());
CREATE OR REPLACE VIEW water_ads.v_dashboard AS SELECT * FROM water_ads.dashboard(now());
INSERT INTO water_ops.schema_version(version,description) VALUES(1,'Initial water monitoring warehouse') ON CONFLICT(version) DO NOTHING;
