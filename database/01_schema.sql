CREATE EXTENSION IF NOT EXISTS postgis;
CREATE SCHEMA IF NOT EXISTS water_ref;
CREATE SCHEMA IF NOT EXISTS water_ods;
CREATE SCHEMA IF NOT EXISTS water_dwd;
CREATE SCHEMA IF NOT EXISTS water_dws;
CREATE SCHEMA IF NOT EXISTS water_ads;
CREATE SCHEMA IF NOT EXISTS water_ops;

CREATE TABLE IF NOT EXISTS water_ops.schema_version (
    version integer PRIMARY KEY,
    description text NOT NULL,
    applied_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS water_ref.zone (
    zone_id text PRIMARY KEY,
    name text NOT NULL,
    boundary public.geometry(Polygon, 4326)
);
CREATE TABLE IF NOT EXISTS water_ref.monitoring_point (
    point_id text PRIMARY KEY,
    name text NOT NULL,
    zone_id text NOT NULL REFERENCES water_ref.zone(zone_id),
    location public.geometry(Point, 4326) NOT NULL,
    enabled boolean NOT NULL DEFAULT true,
    expected_interval_seconds integer NOT NULL DEFAULT 300 CHECK (expected_interval_seconds > 0),
    freshness_seconds integer NOT NULL DEFAULT 900 CHECK (freshness_seconds > 0),
    min_pressure_mpa numeric NOT NULL DEFAULT -0.1,
    max_pressure_mpa numeric NOT NULL DEFAULT 2.0,
    low_limit_mpa numeric NOT NULL DEFAULT 0.18,
    high_limit_mpa numeric NOT NULL DEFAULT 0.60,
    CHECK (min_pressure_mpa < low_limit_mpa AND low_limit_mpa < high_limit_mpa AND high_limit_mpa < max_pressure_mpa)
);
CREATE INDEX IF NOT EXISTS monitoring_point_location_idx ON water_ref.monitoring_point USING gist(location);
CREATE TABLE IF NOT EXISTS water_ref.device_binding (
    source text NOT NULL,
    device_id text NOT NULL,
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    valid_from timestamptz NOT NULL,
    valid_to timestamptz,
    PRIMARY KEY (source, device_id, valid_from),
    CHECK (valid_to IS NULL OR valid_to > valid_from)
);
CREATE TABLE IF NOT EXISTS water_ref.pipe_segment (
    pipe_id text PRIMARY KEY,
    zone_id text REFERENCES water_ref.zone(zone_id),
    diameter_mm integer NOT NULL CHECK (diameter_mm > 0),
    material text,
    geometry public.geometry(LineString, 4326) NOT NULL
);
CREATE INDEX IF NOT EXISTS pipe_segment_geometry_idx ON water_ref.pipe_segment USING gist(geometry);
CREATE TABLE IF NOT EXISTS water_ods.iot_message (
    source text NOT NULL,
    event_id text NOT NULL,
    received_at timestamptz NOT NULL DEFAULT now(),
    payload jsonb NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    processing_status text NOT NULL DEFAULT 'pending' CHECK (processing_status IN ('pending','processed','invalid','waiting_mapping')),
    error_reason text,
    processed_at timestamptz,
    PRIMARY KEY (source, event_id)
);
CREATE INDEX IF NOT EXISTS iot_message_pending_idx ON water_ods.iot_message(received_at) WHERE processing_status IN ('pending','waiting_mapping');
CREATE TABLE IF NOT EXISTS water_dwd.pressure_sample (
    source text NOT NULL,
    event_id text NOT NULL,
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    zone_id text NOT NULL REFERENCES water_ref.zone(zone_id),
    sampled_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL,
    pressure_mpa numeric NOT NULL,
    original_value numeric NOT NULL,
    original_unit text NOT NULL,
    quality text NOT NULL CHECK (quality IN ('GOOD','BAD')),
    PRIMARY KEY (source, event_id),
    FOREIGN KEY (source, event_id) REFERENCES water_ods.iot_message(source, event_id)
);
CREATE INDEX IF NOT EXISTS pressure_sample_point_time_idx ON water_dwd.pressure_sample(point_id, sampled_at DESC);
CREATE INDEX IF NOT EXISTS pressure_sample_zone_time_idx ON water_dwd.pressure_sample(zone_id, sampled_at DESC);
CREATE TABLE IF NOT EXISTS water_dws.pressure_hourly (
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    zone_id text NOT NULL REFERENCES water_ref.zone(zone_id),
    bucket_at timestamptz NOT NULL,
    min_mpa numeric NOT NULL,
    max_mpa numeric NOT NULL,
    avg_mpa numeric NOT NULL,
    valid_samples bigint NOT NULL,
    low_samples bigint NOT NULL,
    high_samples bigint NOT NULL,
    PRIMARY KEY (point_id, zone_id, bucket_at)
);
CREATE TABLE IF NOT EXISTS water_ops.alarm_event (
    alarm_id text PRIMARY KEY,
    point_id text NOT NULL REFERENCES water_ref.monitoring_point(point_id),
    alarm_type text NOT NULL,
    severity text NOT NULL CHECK (severity IN ('critical','warning')),
    signal_state text NOT NULL CHECK (signal_state IN ('active','recovered')),
    workflow text NOT NULL CHECK (workflow IN ('pending','acknowledged','processing','closed')),
    started_at timestamptz NOT NULL,
    recovered_at timestamptz,
    trigger_mpa numeric,
    rule_snapshot jsonb NOT NULL,
    owner text NOT NULL DEFAULT '未指派',
    note text NOT NULL DEFAULT '',
    CHECK (workflow <> 'closed' OR signal_state = 'recovered')
);
CREATE TABLE IF NOT EXISTS water_ops.refresh_run (
    run_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    as_of timestamptz NOT NULL,
    completed_at timestamptz NOT NULL DEFAULT now(),
    accepted_messages integer NOT NULL,
    rejected_messages integer NOT NULL,
    waiting_messages integer NOT NULL
);
CREATE OR REPLACE FUNCTION water_ops.safe_timestamp(value text) RETURNS timestamptz
LANGUAGE plpgsql AS $$
BEGIN
    IF value IS NULL OR value !~ '^\d{4}-\d{2}-\d{2}T.*(Z|[+-]\d{2}:\d{2})$' THEN RETURN NULL; END IF;
    RETURN value::timestamptz;
EXCEPTION WHEN OTHERS THEN RETURN NULL;
END;
$$;
CREATE OR REPLACE FUNCTION water_ops.safe_numeric(value text) RETURNS numeric
LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    IF value IS NULL OR value !~ '^-?\d+(\.\d+)?$' THEN RETURN NULL; END IF;
    RETURN value::numeric;
EXCEPTION WHEN OTHERS THEN RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION water_ops.refresh_warehouse(p_as_of timestamptz DEFAULT now()) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    message record;
    binding record;
    binding_count integer;
    sample_time timestamptz;
    original numeric;
    pressure numeric;
    source_unit text;
    accepted integer := 0;
    rejected integer := 0;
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

