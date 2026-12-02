BEGIN;
-- 并发版本从零开始，MyBatis Plus 更新时比较并递增。
ALTER TABLE water_ops.alarm_event ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
-- 最近一次告警变更时间，由触发器维护。
ALTER TABLE water_ops.alarm_event ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();
-- 告警处置审计与状态更新在同一事务提交。
CREATE TABLE IF NOT EXISTS water_ops.alarm_action (
    -- 审计记录自增主键。
    action_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- 关联告警编号。
    alarm_id text NOT NULL REFERENCES water_ops.alarm_event(alarm_id),
    -- 凭证对应的操作者身份，演示共享凭证记为 demo-operator。
    actor text NOT NULL,
    -- 变更前的人工处置状态。
    from_workflow text NOT NULL,
    -- 变更后的人工处置状态。
    to_workflow text NOT NULL,
    -- 本次保存的处置负责人，不代表认证用户。
    owner text NOT NULL,
    -- 本次保存的处置说明。
    note text NOT NULL,
    -- 本次更新后的告警版本，与告警编号联合唯一。
    version bigint NOT NULL,
    -- 审计记录写入时间，带时区。
    operated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(alarm_id,version)
);
-- 任意告警更新均刷新 updated_at，避免调用端遗漏更新时间。
CREATE OR REPLACE FUNCTION water_ops.touch_alarm() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS alarm_updated_at ON water_ops.alarm_event;
CREATE TRIGGER alarm_updated_at BEFORE UPDATE ON water_ops.alarm_event FOR EACH ROW EXECUTE FUNCTION water_ops.touch_alarm();
DO $$ BEGIN
    IF NOT EXISTS(SELECT FROM pg_roles WHERE rolname='water_api') THEN
        CREATE ROLE water_api LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
    END IF;
END $$;
GRANT CONNECT ON DATABASE water_demo TO water_api;
GRANT USAGE ON SCHEMA water_ref,water_dwd,water_ads,water_ops TO water_api;
GRANT SELECT ON water_ref.zone,water_ref.monitoring_point,water_ref.device_binding,water_ref.pipe_segment,water_dwd.pressure_sample,water_ops.alarm_event TO water_api;
-- API 账号只能修改人工处置和版本列，不能修改设备信号或删除告警。
GRANT UPDATE(workflow,owner,note,version) ON water_ops.alarm_event TO water_api;
GRANT INSERT ON water_ops.alarm_action TO water_api;
GRANT USAGE ON SEQUENCE water_ops.alarm_action_action_id_seq TO water_api;
GRANT EXECUTE ON FUNCTION water_ads.point_status(timestamptz),water_ads.dashboard(timestamptz) TO water_api;
-- 数仓刷新由运维账号执行，应用账号不能触发全量重算。
REVOKE EXECUTE ON FUNCTION water_ops.refresh_warehouse(timestamptz) FROM water_api;
INSERT INTO water_ops.schema_version(version,description) VALUES(5,'API alarm version and audit trail') ON CONFLICT(version) DO NOTHING;
COMMIT;
