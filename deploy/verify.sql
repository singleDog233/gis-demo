DO $$
BEGIN
    IF (SELECT count(*) FROM water_ref.monitoring_point) <> 36 THEN
        RAISE EXCEPTION 'Expected 36 demo monitoring points';
    END IF;
    IF (SELECT count(*) FROM water_ref.zone) <> 6 THEN
        RAISE EXCEPTION 'Expected 6 demo zones';
    END IF;
    IF (SELECT count(*) FROM water_ops.alarm_event) <> 6 THEN
        RAISE EXCEPTION 'Expected 6 demo alarms';
    END IF;
    IF (SELECT count(*) FROM water_dwd.pressure_sample) < 10000 THEN
        RAISE EXCEPTION 'Pressure history was not initialized';
    END IF;
    IF (SELECT count(*) FROM water_ads.point_status('2026-12-01T02:42:00Z')) <> 36 THEN
        RAISE EXCEPTION 'Expected 36 point status records';
    END IF;
    IF (SELECT count(*) FROM water_ref.v_monitoring_point_local_demo WHERE public.ST_SRID(location_local)=990002) <> 36 THEN
        RAISE EXCEPTION 'Local coordinate transformation was not initialized';
    END IF;
    IF (SELECT count(*) FROM water_ref.monitoring_point WHERE ST_X(location) BETWEEN 121.38 AND 121.90 AND ST_Y(location) BETWEEN 29.64 AND 30.00 AND name LIKE '%（演示）') <> 36 THEN
        RAISE EXCEPTION 'Expected 36 Ningbo demo monitoring points';
    END IF;
    IF (SELECT count(*) FROM water_ref.pipe_segment) <> 30 THEN
        RAISE EXCEPTION 'Expected 30 demo pipes';
    END IF;
END $$;
SELECT version(), public.postgis_full_version();
SELECT 'monitoring_points' AS item,count(*) AS total FROM water_ref.monitoring_point
UNION ALL SELECT 'zones',count(*) FROM water_ref.zone
UNION ALL SELECT 'alarms',count(*) FROM water_ops.alarm_event
UNION ALL SELECT 'raw_messages',count(*) FROM water_ods.iot_message
UNION ALL SELECT 'pressure_samples',count(*) FROM water_dwd.pressure_sample
UNION ALL SELECT 'hourly_aggregates',count(*) FROM water_dws.pressure_hourly;
SELECT data_status,count(*) FROM water_ads.point_status('2026-12-01T02:42:00Z') GROUP BY data_status ORDER BY data_status;
