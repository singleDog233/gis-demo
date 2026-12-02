import assert from 'node:assert/strict'
import { mock } from 'node:test'
import TileState from 'ol/TileState.js'
import { createBasemapHealth, configuredTiandituKey, tiandituSessionKey } from '../src/map/basemap-health.ts'
import { readFile } from 'node:fs/promises'
import proj4 from 'proj4'
import { localProjection, layoutToLocal, layoutToLonLat, localToLonLat, localToMap, mapToLocal } from '../src/map/coordinates.ts'
import { createTiandituLayers, isTiandituKey, tiandituRetryUrl } from '../src/map/tianditu.ts'
import { createOfflineLayer, offlineBasemap } from '../src/map/offline.ts'

/** 按当前脚本位置读取样例和投影资源，避免依赖执行目录。 */
const read = path => readFile(new URL(path, import.meta.url), 'utf8')
const fixture = JSON.parse(await read('../src/data/fixture.json'))
assert.equal(fixture.city, '宁波市')
assert.deepEqual(fixture.zones.map(zone => zone.short), ['海曙', '江北', '鄞州', '镇海', '北仑', '奉化'])
assert.equal(new Set(fixture.points.map(point => point.id)).size, 36)
assert.equal(new Set(fixture.pipes.map(pipe => pipe.id)).size, 30)
for (const zone of fixture.zones) {
  assert.equal(fixture.points.filter(point => point.zoneId === zone.id).length, 6)
  assert.equal(fixture.pipes.filter(pipe => pipe.zoneId === zone.id).length, 5)
}
for (const point of fixture.points) {
  const [longitude, latitude] = layoutToLonLat(point.x, point.y)
  assert.ok(longitude >= 121.38 && longitude <= 121.90 && latitude >= 29.64 && latitude <= 30.00, point.id + ' lies within Ningbo demo extent')
  assert.ok(point.name.endsWith('（演示）'))
}
for (const pipe of fixture.pipes) {
  const start = fixture.points.find(point => point.id === pipe.from)
  const end = fixture.points.find(point => point.id === pipe.to)
  assert.ok(start && end && start.id !== end.id)
  assert.equal(start.zoneId, pipe.zoneId)
  assert.equal(end.zoneId, pipe.zoneId)
}
for (const alarm of fixture.alarms) assert.ok(fixture.points.some(point => point.id === alarm.pointId))
console.log('PASS Ningbo extent, six demo zones, node identities, pipe endpoints and alarm references')
assert.equal(offlineBasemap.mode, 'offline')
assert.match(offlineBasemap.url, /^\/maps\/ningbo-[a-f0-9]{12}\.geojson$/)
const offlineData = JSON.parse(await read('../public' + offlineBasemap.url))
assert.equal(offlineData.type, 'FeatureCollection')
assert.equal(offlineData.license, 'ODbL-1.0')
assert.equal(offlineData.snapshot.slice(0, 10), offlineBasemap.snapshot)
assert.deepEqual(offlineData.coverage, offlineBasemap.coverage)
assert.ok(offlineData.features.length > 1000)
assert.equal(new Set(offlineData.features.map(feature => feature.id)).size, offlineData.features.length)
for (const point of fixture.points) {
  const [longitude, latitude] = layoutToLonLat(point.x, point.y)
  const [west, south, east, north] = offlineData.coverage
  assert.ok(longitude >= west && longitude <= east && latitude >= south && latitude <= north)
}
for (const feature of offlineData.features) {
  const coordinates = feature.geometry.type === 'Point' ? [feature.geometry.coordinates] : feature.geometry.coordinates
  assert.ok(coordinates.length >= (feature.geometry.type === 'Point' ? 1 : 2))
  for (const coordinate of coordinates) assert.ok(coordinate.length === 2 && coordinate.every(Number.isFinite))
}
const offlineLayer = createOfflineLayer()
assert.equal(offlineLayer.getSource().getUrl(), offlineBasemap.url)
assert.match(offlineLayer.getSource().getAttributions()({}).join(' '), /OpenStreetMap contributors/)
const parsedOffline = offlineLayer.getSource().getFormat().readFeatures(offlineData)
assert.equal(parsedOffline.length, offlineData.features.length)
assert.ok(parsedOffline.every(feature => feature.getGeometry().getExtent().every(Number.isFinite)))
offlineLayer.getSource().dispose()
offlineLayer.dispose()
console.log('PASS local offline default, licensed fixed snapshot, sensor coverage, geometry validity and OpenLayers parsing')
const prj = (await read('../public/projections/ningbo-demo.prj')).trim()
assert.equal(prj, localProjection.wkt)
assert.ok(Math.hypot(...layoutToLocal(500, 350).map(value => value - 50000)) < 0.001)
for (const point of fixture.points) {
  const local = layoutToLocal(point.x, point.y)
  assert.ok(local.every(Number.isFinite))
  const lonLat = localToLonLat(local)
  const original = layoutToLonLat(point.x, point.y)
  assert.ok(Math.hypot(lonLat[0] - original[0], lonLat[1] - original[1]) < 1e-8)
  assert.ok(Math.hypot(...mapToLocal(localToMap(local)).map((value, index) => value - local[index])) < 0.001)
  const alternate = proj4('EPSG:4326', localProjection.proj4, original)
  assert.ok(Math.hypot(...alternate.map((value, index) => value - local[index])) < 0.001)
}
console.log('PASS .prj/WKT/PROJ agree; all 36 points round-trip within 1 mm')
assert.equal(isTiandituKey(''), false)
assert.equal(isTiandituKey('not-a-key'), false)
assert.throws(() => createTiandituLayers('vector', ''))
const testKey = '0'.repeat(32)
for (const [mode, names] of [['vector', ['vec', 'cva']], ['imagery', ['img', 'cia']]]) {
  const layers = createTiandituLayers(mode, testKey)
  layers.forEach((layer, index) => {
    const source = layer.getSource()
    assert.equal(source.getLayer(), names[index])
    assert.equal(source.getProjection().getCode(), 'EPSG:3857')
    const grid = source.getTileGrid()
    assert.equal(grid.getMatrixIds()[12], '13')
    assert.ok(Math.abs(grid.getResolution(12) - 19.109257071294063) < 1e-9)
    const url = new URL(source.getTileUrlFunction()([12, 6697, 3364], 1, source.getProjection()))
    assert.equal(url.protocol, 'https:')
    assert.match(url.hostname, /^t[0-7]\.tianditu\.gov\.cn$/)
    assert.equal(url.pathname, `/${names[index]}_w/wmts`)
    const query = new Map([...url.searchParams].map(([name, value]) => [name.toLowerCase(), value]))
    assert.equal(query.get('tilematrix'), '13')
    assert.equal(query.get('tilecol'), '6697')
    assert.equal(query.get('tilerow'), '3364')
    assert.equal(query.get('tk'), testKey)
    source.dispose()
    layer.dispose()
  })
}
console.log('PASS vector/imagery WMTS requests use HTTPS, matching annotation layers and correct tile levels')

const health = createBasemapHealth()
health.failed(0)
assert.equal(health.status(), 'loading')
health.loaded(0)
assert.equal(health.status(), 'partial')
health.expire()
assert.equal(health.status(), 'partial')
health.loaded(1)
assert.equal(health.status(), 'ready')
health.failed(0)
assert.equal(health.status(), 'partial')
health.loaded(0)
assert.equal(health.status(), 'ready')
const unavailable = createBasemapHealth()
unavailable.loaded(1)
unavailable.expire()
assert.equal(unavailable.status(), 'offline')
unavailable.loaded(0)
assert.equal(unavailable.status(), 'ready')
console.log('PASS isolated errors retain a usable map; missing labels do not hide the base; late tiles recover after timeout')

const defaultKey = 'a'.repeat(32)
const previousKey = 'b'.repeat(32)
const storage = new Map([['water-tianditu-key', previousKey]])
const session = {getItem: key => storage.get(key) ?? null}
assert.equal(configuredTiandituKey(defaultKey, session), defaultKey)
storage.set(tiandituSessionKey, JSON.stringify({key:previousKey,defaultKey}))
assert.equal(configuredTiandituKey(defaultKey, session), previousKey)
assert.equal(configuredTiandituKey('c'.repeat(32), session), 'c'.repeat(32))
storage.set(tiandituSessionKey, '{invalid-json')
assert.equal(configuredTiandituKey(defaultKey, session), defaultKey)
console.log('PASS legacy keys cannot shadow the deployed default; intentional overrides expire when deployment configuration changes')

assert.equal(new URL(tiandituRetryUrl('https://t7.tianditu.gov.cn/vec_w/wmts?tk='+testKey, 1)).hostname, 't0.tianditu.gov.cn')
mock.timers.enable({apis:['setTimeout']})
try {
  const retryLayers = createTiandituLayers('vector', testKey)
  const source = retryLayers[0].getSource()
  let state = TileState.ERROR
  let loads = 0
  const image = {src:''}
  const original = 'https://t0.tianditu.gov.cn/vec_w/wmts?tk='+testKey
  const tile = {getImage:()=>image,getState:()=>state,load(){loads++;state=TileState.LOADING;source.getTileLoadFunction()(tile,original)}}
  source.getTileLoadFunction()(tile,original)
  source.dispatchEvent({type:'tileloaderror',tile})
  mock.timers.tick(400)
  assert.equal(loads, 1)
  assert.equal(new URL(image.src).hostname, 't1.tianditu.gov.cn')
  state = TileState.ERROR
  source.dispatchEvent({type:'tileloaderror',tile})
  mock.timers.tick(800)
  assert.equal(loads, 2)
  assert.equal(new URL(image.src).hostname, 't2.tianditu.gov.cn')
  state = TileState.ERROR
  source.dispatchEvent({type:'tileloaderror',tile})
  mock.timers.tick(5000)
  assert.equal(loads, 2)
  const cancelled = {getState:()=>TileState.ERROR,load(){throw new Error('disposed layer retried a tile')}}
  source.dispatchEvent({type:'tileloaderror',tile:cancelled})
  retryLayers.forEach(layer=>{layer.getSource().dispose();layer.dispose()})
  mock.timers.tick(5000)
} finally {mock.timers.reset()}
console.log('PASS failed tiles retry twice on alternate hosts with backoff, stop at the limit and cancel on disposal')
