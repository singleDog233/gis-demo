import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { PGlite } from '@electric-sql/pglite'
import { postgis } from '@electric-sql/pglite-postgis'
const database = await PGlite.create({extensions:{postgis}})
const schema = await readFile(new URL('../database/01_schema.sql',import.meta.url),'utf8')
const seed = await readFile(new URL('../database/02_seed_demo.sql',import.meta.url),'utf8')
const fixture = JSON.parse(await readFile(new URL('../src/data/fixture.json',import.meta.url),'utf8'))
const asOf = fixture.asOf
let checks = 0
function check(condition,message){assert.ok(condition,message);checks++;console.log('PASS '+message)}
async function count(table){return Number((await database.query('SELECT count(*) AS total FROM '+table)).rows[0].total)}
async function refresh(time=asOf){await database.query('SELECT water_ops.refresh_warehouse($1::timestamptz)',[time])}
async function ingest(eventId,payload,receivedAt=asOf){await database.query('INSERT INTO water_ods.iot_message(source,event_id,received_at,payload) VALUES($1,$2,$3,$4) ON CONFLICT(source,event_id) DO NOTHING',['demo-iot',eventId,receivedAt,JSON.stringify(payload)])}
const good={deviceId:'PRS-0002',metric:'pressure',sampledAt:asOf,value:320,unit:'kPa',quality:'GOOD'}
try {
 await database.exec(schema)
 await database.exec(seed)
 const projectionSql = await readFile(new URL('../database/04_demo_local_crs.sql',import.meta.url),'utf8')
 await database.exec(projectionSql)
 await database.exec(projectionSql)
 check(await count('water_ref.v_monitoring_point_local_demo')===36,'local projection script can be rerun and exposes all 36 points')
 const origin=(await database.exec('SELECT ST_X(point) AS east,ST_Y(point) AS north FROM (SELECT ST_Transform(ST_SetSRID(ST_MakePoint(114.3,30.59),4326),990001) AS point) origin'))[0].rows[0]
 check(Math.abs(Number(origin.east)-50000)<0.001 && Math.abs(Number(origin.north)-50000)<0.001,'local grid origin maps to E/N 50000 metres')
 const drift=(await database.exec('SELECT max(ST_Distance(ST_Transform(ST_Transform(location,990001),4326),location)) AS drift FROM water_ref.monitoring_point'))[0].rows[0].drift
 check(Number(drift)<1e-8,'PostGIS local coordinates transform back to original coordinates')
 await refresh()
 check(await count('water_ref.monitoring_point')===fixture.points.length,'all 36 fixture points loaded')
 const firstCount=await count('water_dwd.pressure_sample')
 check(firstCount>10000,'24-hour seed contains over 10,000 pressure samples')
 const snapshot=(await database.query('SELECT * FROM water_ads.point_status($1::timestamptz)',[asOf])).rows
 for(const state of ['normal','low','high','offline']) check(snapshot.filter(point=>point.data_status===state).length===fixture.points.filter(point=>point.status===state).length,'dashboard matches frontend status '+state)
 check(snapshot.filter(point=>point.data_status==='offline').every(point=>point.pressure_mpa===null),'offline current values stay null')
 const dashboard=(await database.query('SELECT * FROM water_ads.dashboard($1::timestamptz)',[asOf])).rows
 check(dashboard.reduce((sum,row)=>sum+Number(row.pending_alarms),0)===fixture.alarms.length,'pending alarm denominator matches fixture')
 await database.exec(schema)
 await database.exec(seed)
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

