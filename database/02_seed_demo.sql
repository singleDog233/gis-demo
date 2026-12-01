INSERT INTO water_ref.zone(zone_id,name,boundary) VALUES
('Z01','城西供水区',ST_MakeEnvelope(114.2604,30.588350000000002,114.28794,30.61175,4326)),
('Z02','城北供水区',ST_MakeEnvelope(114.28793999999999,30.588350000000002,114.31548,30.61175,4326)),
('Z03','高新供水区',ST_MakeEnvelope(114.31548,30.588350000000002,114.34302,30.61175,4326)),
('Z04','西南供水区',ST_MakeEnvelope(114.2604,30.56495,114.28794,30.58835,4326)),
('Z05','中心供水区',ST_MakeEnvelope(114.28793999999999,30.56495,114.31548,30.58835,4326)),
('Z06','城东供水区',ST_MakeEnvelope(114.31548,30.56495,114.34302,30.58835,4326))
ON CONFLICT(zone_id) DO NOTHING;

INSERT INTO water_ref.monitoring_point(point_id,name,zone_id,location) VALUES
('P001','西城水厂出口','Z01',ST_SetSRID(ST_MakePoint(114.26328,30.60875),4326)),
('P002','文澜路北段','Z01',ST_SetSRID(ST_MakePoint(114.27705,30.6083),4326)),
('P003','启明路交叉口','Z02',ST_SetSRID(ST_MakePoint(114.29082,30.60875),4326)),
('P004','北苑加压站','Z02',ST_SetSRID(ST_MakePoint(114.30458999999999,30.6083),4326)),
('P005','创新大道东段','Z03',ST_SetSRID(ST_MakePoint(114.31836,30.60875),4326)),
('P006','科创园一期','Z03',ST_SetSRID(ST_MakePoint(114.33212999999999,30.6083),4326)),
('P007','滨江路西段','Z01',ST_SetSRID(ST_MakePoint(114.26445,30.60095),4326)),
('P008','文澜社区入口','Z01',ST_SetSRID(ST_MakePoint(114.27821999999999,30.6005),4326)),
('P009','北湖路中段','Z02',ST_SetSRID(ST_MakePoint(114.29199,30.60095),4326)),
('P010','体育中心南门','Z02',ST_SetSRID(ST_MakePoint(114.30575999999999,30.6005),4326)),
('P011','高新二路末端','Z03',ST_SetSRID(ST_MakePoint(114.31953,30.60095),4326)),
('P012','东湖公园北侧','Z03',ST_SetSRID(ST_MakePoint(114.3333,30.6005),4326)),
('P013','文昌路末端','Z01',ST_SetSRID(ST_MakePoint(114.26328,30.59315),4326)),
('P014','西城医院入口','Z01',ST_SetSRID(ST_MakePoint(114.27705,30.5927),4326)),
('P015','中心水厂出口','Z02',ST_SetSRID(ST_MakePoint(114.29082,30.59315),4326)),
('P016','人民路交叉口','Z02',ST_SetSRID(ST_MakePoint(114.30458999999999,30.5927),4326)),
('P017','数字产业园','Z03',ST_SetSRID(ST_MakePoint(114.31836,30.59315),4326)),
('P018','科技路末端','Z03',ST_SetSRID(ST_MakePoint(114.33212999999999,30.5927),4326)),
('P019','南环路西段','Z04',ST_SetSRID(ST_MakePoint(114.26445,30.58535),4326)),
('P020','西南加压站','Z04',ST_SetSRID(ST_MakePoint(114.27821999999999,30.5849),4326)),
('P021','解放路中段','Z05',ST_SetSRID(ST_MakePoint(114.29199,30.58535),4326)),
('P022','中央广场北侧','Z05',ST_SetSRID(ST_MakePoint(114.30575999999999,30.5849),4326)),
('P023','东城大道西段','Z06',ST_SetSRID(ST_MakePoint(114.31953,30.58535),4326)),
('P024','东城加压站','Z06',ST_SetSRID(ST_MakePoint(114.3333,30.5849),4326)),
('P025','云山路南段','Z04',ST_SetSRID(ST_MakePoint(114.26328,30.57755),4326)),
('P026','青禾社区入口','Z04',ST_SetSRID(ST_MakePoint(114.27705,30.5771),4326)),
('P027','滨江大道中段','Z05',ST_SetSRID(ST_MakePoint(114.29082,30.57755),4326)),
('P028','南湖社区入口','Z05',ST_SetSRID(ST_MakePoint(114.30458999999999,30.5771),4326)),
('P029','东城医院西侧','Z06',ST_SetSRID(ST_MakePoint(114.31836,30.57755),4326)),
('P030','云栖路交叉口','Z06',ST_SetSRID(ST_MakePoint(114.33212999999999,30.5771),4326)),
('P031','西南路末端','Z04',ST_SetSRID(ST_MakePoint(114.26445,30.56975),4326)),
('P032','青禾路南段','Z04',ST_SetSRID(ST_MakePoint(114.27821999999999,30.5693),4326)),
('P033','南城加压站','Z05',ST_SetSRID(ST_MakePoint(114.29199,30.56975),4326)),
('P034','南湖路末端','Z05',ST_SetSRID(ST_MakePoint(114.30575999999999,30.5693),4326)),
('P035','东环路南段','Z06',ST_SetSRID(ST_MakePoint(114.31953,30.56975),4326)),
('P036','东城水厂出口','Z06',ST_SetSRID(ST_MakePoint(114.3333,30.5693),4326))
ON CONFLICT(point_id) DO NOTHING;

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

INSERT INTO water_ref.pipe_segment(pipe_id,zone_id,diameter_mm,material,geometry)
SELECT 'DEMO-PIPE-' || point.point_id, point.zone_id, 300, '演示球墨铸铁', ST_MakeLine(point.location, following.location)
FROM water_ref.monitoring_point point JOIN water_ref.monitoring_point following ON following.point_id='P' || lpad((substring(point.point_id from 2)::integer+1)::text,3,'0')
WHERE substring(point.point_id from 2)::integer % 6 <> 0 AND point.point_id LIKE 'P%'
ON CONFLICT(pipe_id) DO NOTHING;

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
('AL-20261201-002','P027','high','critical','active','acknowledged','2026-12-01T02:31:00Z',NULL,0.624,'{"thresholdMpa":0.6,"demo":true}','张工','已联系中心区运维核查泵站工况。'),
('AL-20261201-003','P021','low','warning','active','processing','2026-12-01T02:35:00Z',NULL,0.163,'{"thresholdMpa":0.18,"demo":true}','李工','正在现场检查关联阀门。'),
('AL-20261201-004','P006','offline','warning','active','pending','2026-12-01T01:27:00Z',NULL,NULL,'{"thresholdMpa":null,"demo":true}','未指派',''),
('AL-20261201-005','P032','offline','warning','active','acknowledged','2026-12-01T01:27:00Z',NULL,NULL,'{"thresholdMpa":null,"demo":true}','王工','检查设备电源与通信状态。'),
('AL-20261201-006','P010','low','warning','recovered','processing','2026-12-01T00:18:00Z','2026-12-01T01:05:00Z',0.159,'{"thresholdMpa":0.18,"demo":true}','张工','09:05 压力已恢复，等待复核。')
ON CONFLICT(alarm_id) DO NOTHING;

