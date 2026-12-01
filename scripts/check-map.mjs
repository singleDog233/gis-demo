import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import proj4 from 'proj4'
import { localProjection, layoutToLocal, layoutToLonLat, localToLonLat, localToMap, mapToLocal } from '../src/map/coordinates.ts'
import { createTiandituLayers, isTiandituKey } from '../src/map/tianditu.ts'

const read = path => readFile(new URL(path, import.meta.url), 'utf8')
const fixture = JSON.parse(await read('../src/data/fixture.json'))
const prj = (await read('../public/projections/chengchuan-demo.prj')).trim()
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
