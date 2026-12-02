import { readFile, writeFile, mkdir } from 'node:fs/promises'
import { createHash } from 'node:crypto'
import LineString from 'ol/geom/LineString.js'

/** 命令行指定的已下载 Overpass JSON 路径；本脚本不发起网络抓取。 */
const input = process.argv[2]
if (!input) throw new Error('Usage: node scripts/prepare-offline-map.mjs <Overpass JSON file>')
/** OSM 原始导出，须包含完整几何和来源时间戳。 */
const raw = JSON.parse(await readFile(input, 'utf8'))
if (raw.remark || !raw.elements?.length || !raw.osm3s?.timestamp_osm_base) throw new Error('Incomplete OSM extract')
/** 仅保留道路、水系、海岸线和地名，简化线条用于演示底图。 */
const features = raw.elements.flatMap(element => {
  const tags = element.tags ?? {}
  const kind = tags.highway ? 'road' : tags.waterway ? 'waterway' : tags.natural === 'coastline' ? 'coastline' : tags.place ? 'place' : undefined
  if (!kind) return []
  let geometry
  if (element.type === 'node') {
    geometry = { type: 'Point', coordinates: [element.lon, element.lat] }
  } else {
    if (!element.geometry?.every(point => Number.isFinite(point.lon) && Number.isFinite(point.lat))) throw new Error('Missing way geometry')
    const coordinates = new LineString(element.geometry.map(point => [point.lon, point.lat])).simplify(0.00003).getCoordinates().map(point => point.map(value => Number(value.toFixed(5))))
    if (coordinates.length < 2) return []
    geometry = { type: 'LineString', coordinates }
  }
  return [{ type: 'Feature', id: `${element.type}/${element.id}`, properties: { kind, class: tags.highway ?? tags.waterway ?? tags.place ?? 'coastline', name: tags['name:zh'] ?? tags.name ?? '' }, geometry }]
})
/** 输出 GeoJSON，保留覆盖范围、OSM 来源、许可与原始快照时间。 */
const collection = { type: 'FeatureCollection', name: '宁波离线底图', coverage: [121.25, 29.55, 122.05, 30.10], source: 'OpenStreetMap contributors via Overpass API', sourceUrl: 'https://www.openstreetmap.org/copyright', license: 'ODbL-1.0', licenseUrl: 'https://opendatacommons.org/licenses/odbl/1-0/', snapshot: raw.osm3s.timestamp_osm_base, features }
/** 待写入的完整内容，作为文件摘要的唯一输入。 */
const content = JSON.stringify(collection) + '\n'
/** 内容摘要的前 12 位，用于静态资源版本命名。 */
const hash = createHash('sha256').update(content).digest('hex').slice(0, 12)
/** 带摘要的离线底图文件名。 */
const filename = `ningbo-${hash}.geojson`
/** 项目公开地图资源目录。 */
const destination = new URL('../public/maps/', import.meta.url)
await mkdir(destination, { recursive: true })
await writeFile(new URL(filename, destination), content)
console.log(JSON.stringify({ filename, features: features.length, bytes: Buffer.byteLength(content), snapshot: collection.snapshot }))
