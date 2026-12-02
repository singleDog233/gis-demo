import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { PGlite } from '@electric-sql/pglite'
import { postgis } from '@electric-sql/pglite-postgis'
/** 使用内存 PostgreSQL/PostGIS 验证数仓脚本，不连接部署数据库。 */
const database = await PGlite.create({extensions:{postgis}})
const schema = await readFile(new URL('../database/01_schema.sql',import.meta.url),'utf8')
const seed = await readFile(new URL('../database/02_seed_demo.sql',import.meta.url),'utf8')
const fixture = JSON.parse(await readFile(new URL('../src/data/fixture.json',import.meta.url),'utf8'))
/** 样例统一业务时刻，确保重复运行结果一致。 */
const asOf = fixture.asOf
/** 将旧样例画布位置换算为宁波虚构经纬度，与初始化脚本保持一致。 */
const lonLat = point => [121.55+(point.x-500)*0.0006,29.86+(350-point.y)*0.00045]
/** 已通过的断言数量。 */
let checks = 0
/** 执行断言并输出单项结果。 */
function check(condition,message){assert.ok(condition,message);checks++;console.log('PASS '+message)}
/** 查询测试代码指定表的行数；表名仅来自脚本常量。 */
async function count(table){return Number((await database.query('SELECT count(*) AS total FROM '+table)).rows[0].total)}
/** 在指定业务时刻运行完整数仓刷新。 */
async function refresh(time=asOf){await database.query('SELECT water_ops.refresh_warehouse($1::timestamptz)',[time])}
/** 写入带幂等键的测试 IoT 原始报文，重复报文不重复插入。 */
async function ingest(eventId,payload,receivedAt=asOf){await database.query('INSERT INTO water_ods.iot_message(source,event_id,received_at,payload) VALUES($1,$2,$3,$4) ON CONFLICT(source,event_id) DO NOTHING',['demo-iot',eventId,receivedAt,JSON.stringify(payload)])}
const good={deviceId:'PRS-0002',metric:'pressure',sampledAt:asOf,value:320,unit:'kPa',quality:'GOOD'}
try {
 await database.exec(schema)
 await database.exec(seed)
 const projectionSql = await readFile(new URL('../database/04_demo_local_crs.sql',import.meta.url),'utf8')
 await database.exec("CREATE VIEW water_ref.v_monitoring_point_local_demo AS SELECT point_id,name,zone_id,location AS location_local FROM water_ref.monitoring_point")
 await database.exec(projectionSql)
 await database.exec(projectionSql)
 check(await count('water_ref.v_monitoring_point_local_demo')===36,'local projection script can be rerun and exposes all 36 points')
 const origin=(await database.exec('SELECT ST_X(point) AS east,ST_Y(point) AS north FROM (SELECT ST_Transform(ST_SetSRID(ST_MakePoint(121.55,29.86),4326),990002) AS point) origin'))[0].rows[0]
 check(Math.abs(Number(origin.east)-50000)<0.001 && Math.abs(Number(origin.north)-50000)<0.001,'local grid origin maps to E/N 50000 metres')
 const drift=(await database.exec('SELECT max(ST_Distance(ST_Transform(ST_Transform(location,990002),4326),location)) AS drift FROM water_ref.monitoring_point'))[0].rows[0].drift
 check(Number(drift)<1e-8,'PostGIS local coordinates transform back to original coordinates')
 await refresh()
 check(await count('water_ref.monitoring_point')===fixture.points.length,'all 36 fixture points loaded')
 const seededPoints=(await database.query('SELECT point_id,name,zone_id,ST_X(location) AS longitude,ST_Y(location) AS latitude FROM water_ref.monitoring_point')).rows
 check(fixture.points.every(point=>{const actual=seededPoints.find(row=>row.point_id===point.id);const coordinate=lonLat(point);return actual&&actual.name===point.name&&actual.zone_id===point.zoneId&&Math.abs(Number(actual.longitude)-coordinate[0])<1e-8&&Math.abs(Number(actual.latitude)-coordinate[1])<1e-8}),'all Ningbo names, zone assignments and coordinates match frontend')
 const seededPipes=(await database.query('SELECT pipe_id,zone_id,diameter_mm,ST_AsGeoJSON(geometry)::json AS geometry FROM water_ref.pipe_segment')).rows
 check(seededPipes.length===30&&fixture.pipes.every(pipe=>{const actual=seededPipes.find(row=>row.pipe_id===pipe.id);const expected=[lonLat(fixture.points.find(point=>point.id===pipe.from)),lonLat(fixture.points.find(point=>point.id===pipe.to))];return actual&&actual.zone_id===pipe.zoneId&&actual.diameter_mm===pipe.diameter&&actual.geometry.coordinates.every((coordinate,index)=>coordinate.every((value,axis)=>Math.abs(value-expected[index][axis])<1e-8))}),'all 30 pipe geometries and diameters match frontend endpoints')
 check(Number((await database.query('SELECT count(*) AS total FROM water_ref.monitoring_point point JOIN water_ref.zone zone USING(zone_id) WHERE ST_Covers(zone.boundary,point.location)')).rows[0].total)===36,'all monitoring points lie within their demo supply envelopes')
 const firstCount=await count('water_dwd.pressure_sample')
 check(firstCount>10000,'24-hour seed contains over 10,000 pressure samples')
 const snapshot=(await database.query('SELECT * FROM water_ads.point_status($1::timestamptz)',[asOf])).rows
 for(const state of ['normal','low','high','offline']) check(snapshot.filter(point=>point.data_status===state).length===fixture.points.filter(point=>point.status===state).length,'dashboard matches frontend status '+state)
 check(snapshot.filter(point=>point.data_status==='offline').every(point=>point.pressure_mpa===null),'offline current values stay null')
 const dashboard=(await database.query('SELECT * FROM water_ads.dashboard($1::timestamptz)',[asOf])).rows
 check(dashboard.reduce((sum,row)=>sum+Number(row.pending_alarms),0)===fixture.alarms.length,'pending alarm denominator matches fixture')
 await database.exec(schema)
 await database.exec("UPDATE water_ref.monitoring_point SET name='old demo point',location=ST_SetSRID(ST_MakePoint(114.3,30.59),4326) WHERE point_id='P001'; UPDATE water_ref.zone SET name='old demo zone' WHERE zone_id='Z01'; UPDATE water_ref.pipe_segment SET diameter_mm=999 WHERE pipe_id='DEMO-PIPE-P001'")
 await database.exec(seed)
 const migrated=(await database.query("SELECT name,ST_X(location) AS longitude FROM water_ref.monitoring_point WHERE point_id='P001'")).rows[0]
 check(migrated.name===fixture.points[0].name&&Math.abs(Number(migrated.longitude)-lonLat(fixture.points[0])[0])<1e-8,'rerunning seed upgrades existing demo point names and coordinates')
 check((await database.query("SELECT name FROM water_ref.zone WHERE zone_id='Z01'")).rows[0].name===fixture.zones[0].name&&(await database.query("SELECT diameter_mm FROM water_ref.pipe_segment WHERE pipe_id='DEMO-PIPE-P001'")).rows[0].diameter_mm===fixture.pipes[0].diameter,'rerunning seed upgrades existing zones and pipes')
 await refresh()
 check(await count('water_dwd.pressure_sample')===firstCount,'schema, seed and refresh can be rerun without duplicates')
 await ingest('check-unit',good)
 await ingest('check-unit',good)
 await refresh()
 check(await count('water_dwd.pressure_sample')===firstCount+1,'duplicate source event is idempotent')
 const converted=(await database.query("SELECT pressure_mpa FROM water_dwd.pressure_sample WHERE event_id='check-unit'")).rows[0]
 check(Number(converted.pressure_mpa)===.32,'320 kPa converts to 0.32 MPa')
 await ingest('check-bad-value',{...good,value:'broken'})
 await ingest('check-bad-time',{...good,sampledAt:'2026-12-01 10:42:00'})
 await ingest('check-bad-unit',{...good,unit:'unknown'})
 await ingest('check-future',{...good,sampledAt:'2026-12-01T04:42:00Z'})
 await refresh()
 check(Number((await database.query("SELECT count(*) AS total FROM water_ods.iot_message WHERE processing_status='invalid'")).rows[0].total)===4,'invalid values, timezone-less timestamps, units and future samples quarantined')
 await ingest('check-late',{...good,deviceId:'PRS-0013',sampledAt:'2026-11-30T12:00:00Z',value:.5,unit:'MPa'})
 await refresh()
 const latest=(await database.query("SELECT * FROM water_ads.point_status($1::timestamptz) WHERE point_id='P013'",[asOf])).rows[0]
 check(latest.data_status==='low'&&Number(latest.pressure_mpa)===.142,'late sample does not overwrite current low pressure')
 await ingest('check-mapping',{...good,deviceId:'UNMAPPED'})
 await refresh()
 check((await database.query("SELECT processing_status FROM water_ods.iot_message WHERE event_id='check-mapping'")).rows[0].processing_status==='waiting_mapping','unmapped device stays recoverable')
 await database.query("INSERT INTO water_ref.device_binding VALUES('demo-iot','UNMAPPED','P002','2026-01-01T00:00:00Z',NULL)")
 await refresh()
 check((await database.query("SELECT processing_status FROM water_ods.iot_message WHERE event_id='check-mapping'")).rows[0].processing_status==='processed','waiting device is processed after mapping is supplied')
 const sums=(await database.query("SELECT (SELECT sum(valid_samples) FROM water_dws.pressure_hourly) AS aggregated,(SELECT count(*) FROM water_dwd.pressure_sample WHERE quality='GOOD' AND sampled_at<=$1::timestamptz AND received_at<=$1::timestamptz) AS detailed",[asOf])).rows[0]
 check(Number(sums.aggregated)===Number(sums.detailed),'hourly sample totals reconcile with detailed valid rows')
 await ingest('check-bad-quality',{...good,sampledAt:'2026-12-01T02:42:01Z',quality:'BAD'},'2026-12-01T02:42:01Z')
 await refresh('2026-12-01T02:42:02Z')
 const invalid=(await database.query("SELECT * FROM water_ads.point_status($1::timestamptz) WHERE point_id='P002'",['2026-12-01T02:42:02Z'])).rows[0]
 check(invalid.data_status==='invalid'&&invalid.pressure_mpa===null,'new bad-quality sample cannot appear healthy')
 console.log('Verified '+checks+' warehouse behaviors using embedded PostgreSQL + PostGIS. No external database was modified.')
} finally {await database.close()}
