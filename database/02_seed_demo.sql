INSERT INTO water_ref.zone(zone_id,name,boundary) VALUES
('Z01','海曙演示供水区',ST_MakeEnvelope(121.439,29.848,121.547,29.884,4326)),
('Z02','江北演示供水区',ST_MakeEnvelope(121.445,29.894,121.563,29.982,4326)),
('Z03','鄞州演示供水区',ST_MakeEnvelope(121.542,29.807,121.657,29.857,4326)),
('Z04','镇海演示供水区',ST_MakeEnvelope(121.589,29.935,121.715,29.994,4326)),
('Z05','北仑演示供水区',ST_MakeEnvelope(121.75,29.876,121.893,29.935,4326)),
('Z06','奉化演示供水区',ST_MakeEnvelope(121.379,29.644,121.443,29.739,4326))
ON CONFLICT(zone_id) DO UPDATE SET name=EXCLUDED.name,boundary=EXCLUDED.boundary;

INSERT INTO water_ref.monitoring_point(point_id,name,zone_id,location) VALUES
('P001','海曙·西郊输水入口（演示）','Z01',ST_SetSRID(ST_MakePoint(121.445,29.868),4326)),
('P002','海曙·集士港支线（演示）','Z01',ST_SetSRID(ST_MakePoint(121.462,29.861),4326)),
('P003','海曙·望春压力点（演示）','Z01',ST_SetSRID(ST_MakePoint(121.483,29.878),4326)),
('P004','海曙·西部生活区（演示）','Z01',ST_SetSRID(ST_MakePoint(121.501,29.871),4326)),
('P005','海曙·月湖周边支线（演示）','Z01',ST_SetSRID(ST_MakePoint(121.532,29.867),4326)),
('P006','海曙·海曙末梢点（演示）','Z01',ST_SetSRID(ST_MakePoint(121.541,29.854),4326)),
('P007','江北·慈城片区入口（演示）','Z02',ST_SetSRID(ST_MakePoint(121.451,29.976),4326)),
('P008','江北·江北西部支线（演示）','Z02',ST_SetSRID(ST_MakePoint(121.475,29.954),4326)),
('P009','江北·洪塘压力点（演示）','Z02',ST_SetSRID(ST_MakePoint(121.502,29.944),4326)),
('P010','江北·江北居住区（演示）','Z02',ST_SetSRID(ST_MakePoint(121.522,29.928),4326)),
('P011','江北·文教片区支线（演示）','Z02',ST_SetSRID(ST_MakePoint(121.543,29.911),4326)),
('P012','江北·三江北岸末梢（演示）','Z02',ST_SetSRID(ST_MakePoint(121.557,29.9),4326)),
('P013','鄞州·钟公庙末梢点（演示）','Z03',ST_SetSRID(ST_MakePoint(121.548,29.834),4326)),
('P014','鄞州·鄞州中心支线（演示）','Z03',ST_SetSRID(ST_MakePoint(121.562,29.825),4326)),
('P015','鄞州·南部商务区入口（演示）','Z03',ST_SetSRID(ST_MakePoint(121.578,29.813),4326)),
('P016','鄞州·下应片区压力点（演示）','Z03',ST_SetSRID(ST_MakePoint(121.612,29.818),4326)),
('P017','鄞州·东部新城支线（演示）','Z03',ST_SetSRID(ST_MakePoint(121.628,29.851),4326)),
('P018','鄞州·邱隘末梢点（演示）','Z03',ST_SetSRID(ST_MakePoint(121.651,29.85),4326)),
('P019','镇海·庄市片区入口（演示）','Z04',ST_SetSRID(ST_MakePoint(121.595,29.941),4326)),
('P020','镇海·镇海新城支线（演示）','Z04',ST_SetSRID(ST_MakePoint(121.628,29.965),4326)),
('P021','镇海·骆驼末梢点（演示）','Z04',ST_SetSRID(ST_MakePoint(121.602,29.988),4326)),
('P022','镇海·镇海北部压力点（演示）','Z04',ST_SetSRID(ST_MakePoint(121.651,29.987),4326)),
('P023','镇海·蛟川片区支线（演示）','Z04',ST_SetSRID(ST_MakePoint(121.681,29.97),4326)),
('P024','镇海·招宝山片区末梢（演示）','Z04',ST_SetSRID(ST_MakePoint(121.709,29.954),4326)),
('P025','北仑·小港片区入口（演示）','Z05',ST_SetSRID(ST_MakePoint(121.756,29.929),4326)),
('P026','北仑·北仑西部支线（演示）','Z05',ST_SetSRID(ST_MakePoint(121.787,29.917),4326)),
('P027','北仑·新碶高压点（演示）','Z05',ST_SetSRID(ST_MakePoint(121.831,29.905),4326)),
('P028','北仑·大碶片区压力点（演示）','Z05',ST_SetSRID(ST_MakePoint(121.802,29.882),4326)),
('P029','北仑·霞浦片区支线（演示）','Z05',ST_SetSRID(ST_MakePoint(121.862,29.901),4326)),
('P030','北仑·北仑东部末梢（演示）','Z05',ST_SetSRID(ST_MakePoint(121.887,29.889),4326)),
('P031','奉化·江口片区入口（演示）','Z06',ST_SetSRID(ST_MakePoint(121.428,29.733),4326)),
('P032','奉化·奉化北部通信点（演示）','Z06',ST_SetSRID(ST_MakePoint(121.427,29.711),4326)),
('P033','奉化·岳林片区支线（演示）','Z06',ST_SetSRID(ST_MakePoint(121.437,29.68),4326)),
('P034','奉化·锦屏片区压力点（演示）','Z06',ST_SetSRID(ST_MakePoint(121.407,29.665),4326)),
('P035','奉化·奉化西部支线（演示）','Z06',ST_SetSRID(ST_MakePoint(121.385,29.679),4326)),
('P036','奉化·奉化末梢点（演示）','Z06',ST_SetSRID(ST_MakePoint(121.402,29.65),4326))
ON CONFLICT(point_id) DO UPDATE SET name=EXCLUDED.name,zone_id=EXCLUDED.zone_id,location=EXCLUDED.location;

INSERT INTO water_ref.device_binding(source,device_id,point_id,valid_from) VALUES
('demo-iot','PRS-0001','P001','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0002','P002','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0003','P003','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0004','P004','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0005','P005','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0006','P006','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0007','P007','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0008','P008','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0009','P009','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0010','P010','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0011','P011','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0012','P012','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0013','P013','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0014','P014','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0015','P015','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0016','P016','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0017','P017','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0018','P018','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0019','P019','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0020','P020','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0021','P021','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0022','P022','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0023','P023','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0024','P024','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0025','P025','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0026','P026','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0027','P027','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0028','P028','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0029','P029','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0030','P030','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0031','P031','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0032','P032','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0033','P033','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0034','P034','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0035','P035','2026-01-01T00:00:00Z'),
('demo-iot','PRS-0036','P036','2026-01-01T00:00:00Z')
ON CONFLICT(source,device_id,valid_from) DO NOTHING;

INSERT INTO water_ref.pipe_segment(pipe_id,zone_id,diameter_mm,material,geometry) VALUES
('DEMO-PIPE-P001','Z01',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.445,29.868),4326),ST_SetSRID(ST_MakePoint(121.462,29.861),4326))),
('DEMO-PIPE-P002','Z01',300,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.462,29.861),4326),ST_SetSRID(ST_MakePoint(121.483,29.878),4326))),
('DEMO-PIPE-P003','Z01',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.483,29.878),4326),ST_SetSRID(ST_MakePoint(121.501,29.871),4326))),
('DEMO-PIPE-P004','Z01',600,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.501,29.871),4326),ST_SetSRID(ST_MakePoint(121.532,29.867),4326))),
('DEMO-PIPE-P005','Z01',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.532,29.867),4326),ST_SetSRID(ST_MakePoint(121.541,29.854),4326))),
('DEMO-PIPE-P007','Z02',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.451,29.976),4326),ST_SetSRID(ST_MakePoint(121.475,29.954),4326))),
('DEMO-PIPE-P008','Z02',600,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.475,29.954),4326),ST_SetSRID(ST_MakePoint(121.502,29.944),4326))),
('DEMO-PIPE-P009','Z02',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.502,29.944),4326),ST_SetSRID(ST_MakePoint(121.522,29.928),4326))),
('DEMO-PIPE-P010','Z02',300,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.522,29.928),4326),ST_SetSRID(ST_MakePoint(121.543,29.911),4326))),
('DEMO-PIPE-P011','Z02',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.543,29.911),4326),ST_SetSRID(ST_MakePoint(121.557,29.9),4326))),
('DEMO-PIPE-P013','Z03',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.548,29.834),4326),ST_SetSRID(ST_MakePoint(121.562,29.825),4326))),
('DEMO-PIPE-P014','Z03',300,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.562,29.825),4326),ST_SetSRID(ST_MakePoint(121.578,29.813),4326))),
('DEMO-PIPE-P015','Z03',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.578,29.813),4326),ST_SetSRID(ST_MakePoint(121.612,29.818),4326))),
('DEMO-PIPE-P016','Z03',600,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.612,29.818),4326),ST_SetSRID(ST_MakePoint(121.628,29.851),4326))),
('DEMO-PIPE-P017','Z03',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.628,29.851),4326),ST_SetSRID(ST_MakePoint(121.651,29.85),4326))),
('DEMO-PIPE-P019','Z04',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.595,29.941),4326),ST_SetSRID(ST_MakePoint(121.628,29.965),4326))),
('DEMO-PIPE-P020','Z04',600,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.628,29.965),4326),ST_SetSRID(ST_MakePoint(121.602,29.988),4326))),
('DEMO-PIPE-P021','Z04',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.602,29.988),4326),ST_SetSRID(ST_MakePoint(121.651,29.987),4326))),
('DEMO-PIPE-P022','Z04',300,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.651,29.987),4326),ST_SetSRID(ST_MakePoint(121.681,29.97),4326))),
('DEMO-PIPE-P023','Z04',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.681,29.97),4326),ST_SetSRID(ST_MakePoint(121.709,29.954),4326))),
('DEMO-PIPE-P025','Z05',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.756,29.929),4326),ST_SetSRID(ST_MakePoint(121.787,29.917),4326))),
('DEMO-PIPE-P026','Z05',300,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.787,29.917),4326),ST_SetSRID(ST_MakePoint(121.831,29.905),4326))),
('DEMO-PIPE-P027','Z05',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.831,29.905),4326),ST_SetSRID(ST_MakePoint(121.802,29.882),4326))),
('DEMO-PIPE-P028','Z05',600,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.802,29.882),4326),ST_SetSRID(ST_MakePoint(121.862,29.901),4326))),
('DEMO-PIPE-P029','Z05',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.862,29.901),4326),ST_SetSRID(ST_MakePoint(121.887,29.889),4326))),
('DEMO-PIPE-P031','Z06',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.428,29.733),4326),ST_SetSRID(ST_MakePoint(121.427,29.711),4326))),
('DEMO-PIPE-P032','Z06',600,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.427,29.711),4326),ST_SetSRID(ST_MakePoint(121.437,29.68),4326))),
('DEMO-PIPE-P033','Z06',200,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.437,29.68),4326),ST_SetSRID(ST_MakePoint(121.407,29.665),4326))),
('DEMO-PIPE-P034','Z06',300,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.407,29.665),4326),ST_SetSRID(ST_MakePoint(121.385,29.679),4326))),
('DEMO-PIPE-P035','Z06',400,'演示球墨铸铁',ST_MakeLine(ST_SetSRID(ST_MakePoint(121.385,29.679),4326),ST_SetSRID(ST_MakePoint(121.402,29.65),4326)))
ON CONFLICT(pipe_id) DO UPDATE SET zone_id=EXCLUDED.zone_id,diameter_mm=EXCLUDED.diameter_mm,material=EXCLUDED.material,geometry=EXCLUDED.geometry;

WITH settings AS (
    SELECT * FROM (VALUES
('P001','PRS-0001','normal',0.292::numeric),
('P002','PRS-0002','normal',0.309::numeric),
('P003','PRS-0003','normal',0.326::numeric),
('P004','PRS-0004','normal',0.343::numeric),
('P005','PRS-0005','normal',0.36::numeric),
('P006','PRS-0006','offline',NULL::numeric),
('P007','PRS-0007','normal',0.299::numeric),
('P008','PRS-0008','normal',0.316::numeric),
('P009','PRS-0009','normal',0.333::numeric),
('P010','PRS-0010','normal',0.35::numeric),
('P011','PRS-0011','normal',0.367::numeric),
('P012','PRS-0012','normal',0.384::numeric),
('P013','PRS-0013','low',0.142::numeric),
('P014','PRS-0014','normal',0.323::numeric),
('P015','PRS-0015','normal',0.34::numeric),
('P016','PRS-0016','normal',0.357::numeric),
('P017','PRS-0017','normal',0.374::numeric),
('P018','PRS-0018','normal',0.296::numeric),
('P019','PRS-0019','normal',0.313::numeric),
('P020','PRS-0020','normal',0.33::numeric),
('P021','PRS-0021','low',0.163::numeric),
('P022','PRS-0022','normal',0.364::numeric),
('P023','PRS-0023','normal',0.381::numeric),
('P024','PRS-0024','normal',0.303::numeric),
('P025','PRS-0025','normal',0.32::numeric),
('P026','PRS-0026','normal',0.337::numeric),
('P027','PRS-0027','high',0.624::numeric),
('P028','PRS-0028','normal',0.371::numeric),
('P029','PRS-0029','normal',0.293::numeric),
('P030','PRS-0030','normal',0.31::numeric),
('P031','PRS-0031','normal',0.327::numeric),
('P032','PRS-0032','offline',NULL::numeric),
('P033','PRS-0033','normal',0.361::numeric),
('P034','PRS-0034','normal',0.378::numeric),
('P035','PRS-0035','normal',0.3::numeric),
('P036','PRS-0036','normal',0.317::numeric)
    ) AS entries(point_id,device_id,status,latest_mpa)
), samples AS (
    SELECT settings.*, moment,
        CASE WHEN status IN ('low','high') AND moment>='2026-12-01T02:42:00Z'::timestamptz-interval '20 minutes' THEN latest_mpa
             WHEN moment='2026-12-01T02:42:00Z'::timestamptz AND latest_mpa IS NOT NULL THEN latest_mpa
             ELSE round((0.34+sin(extract(epoch FROM moment)/2400+substring(point_id FROM 2)::integer)*0.025)::numeric,3) END AS pressure
    FROM settings CROSS JOIN generate_series('2026-11-30T02:42:00Z'::timestamptz,'2026-12-01T02:42:00Z'::timestamptz,interval '5 minutes') AS times(moment)
    WHERE status<>'offline' OR moment<='2026-12-01T01:12:00Z'::timestamptz
)
INSERT INTO water_ods.iot_message(source,event_id,received_at,payload)
SELECT 'demo-iot','DEMO-' || point_id || '-' || extract(epoch FROM moment)::bigint,moment,
    jsonb_build_object('deviceId',device_id,'metric','pressure','sampledAt',to_char(moment AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS"Z"'),'value',pressure,'unit','MPa','quality','GOOD')
FROM samples ON CONFLICT(source,event_id) DO NOTHING;

INSERT INTO water_ops.alarm_event(alarm_id,point_id,alarm_type,severity,signal_state,workflow,started_at,recovered_at,trigger_mpa,rule_snapshot,owner,note) VALUES
('AL-20261201-001','P013','low','critical','active','pending','2026-12-01T02:24:00Z',NULL,0.142,'{"thresholdMpa":0.18,"demo":true}','未指派',''),
('AL-20261201-002','P027','high','critical','active','acknowledged','2026-12-01T02:31:00Z',NULL,0.624,'{"thresholdMpa":0.6,"demo":true}','张工','已联系北仑演示区运维核查泵站工况。'),
('AL-20261201-003','P021','low','warning','active','processing','2026-12-01T02:35:00Z',NULL,0.163,'{"thresholdMpa":0.18,"demo":true}','李工','正在现场检查关联阀门。'),
('AL-20261201-004','P006','offline','warning','active','pending','2026-12-01T01:27:00Z',NULL,NULL,'{"thresholdMpa":null,"demo":true}','未指派',''),
('AL-20261201-005','P032','offline','warning','active','acknowledged','2026-12-01T01:27:00Z',NULL,NULL,'{"thresholdMpa":null,"demo":true}','王工','检查设备电源与通信状态。'),
('AL-20261201-006','P010','low','warning','recovered','processing','2026-12-01T00:18:00Z','2026-12-01T01:05:00Z',0.159,'{"thresholdMpa":0.18,"demo":true}','张工','09:05 压力已恢复，等待复核。')
ON CONFLICT(alarm_id) DO NOTHING;

UPDATE water_ops.alarm_event
SET note='已联系北仑演示区运维核查泵站工况。'
WHERE alarm_id='AL-20261201-002' AND note='已联系中心区运维核查泵站工况。';
