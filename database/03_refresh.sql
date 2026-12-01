SELECT water_ops.refresh_warehouse(:'as_of'::timestamptz);
SELECT * FROM water_ads.dashboard(:'as_of'::timestamptz) ORDER BY zone_id;
SELECT processing_status,count(*) FROM water_ods.iot_message GROUP BY processing_status ORDER BY processing_status;

