import GeoJSON from 'ol/format/GeoJSON.js'
import VectorLayer from 'ol/layer/Vector.js'
import VectorSource from 'ol/source/Vector.js'
import { transformExtent } from 'ol/proj.js'
import { Style, Stroke, Fill, Text } from 'ol/style.js'

/** 固定版宁波离线底图配置，无定时更新或外部瓦片请求。 */
export const offlineBasemap = {
 /** 默认底图模式。 */
 mode: 'offline' as const,
 /** 本地 GeoJSON 地址，文件名摘要用于区分内容版本。 */
 url: '/maps/ningbo-a7647e2a77c0.geojson',
 /** WGS84 覆盖范围：[最小经度, 最小纬度, 最大经度, 最大纬度]。 */
 coverage: [121.25, 29.55, 122.05, 30.10],
 /** 本地快照版本日期，不代表所有 OSM 要素的测绘时间。 */
 snapshot: '2026-12-02',
}

/** 读取本地 OSM 道路、水系和地名，按分辨率控制细节并保留来源署名。 */
export function createOfflineLayer() {
 /** 从本地 WGS84 GeoJSON 读取并投影到地图坐标。 */
 const source = new VectorSource({
  url: offlineBasemap.url,
  format: new GeoJSON({dataProjection:'EPSG:4326',featureProjection:'EPSG:3857'}),
  attributions: '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap contributors</a> · <a href="/maps/ODbL-1.0.txt" target="_blank" rel="noopener">ODbL</a>',
 })
 /** 按道路等级复用描边样式。 */
 const roads = {
  major: new Style({stroke:new Stroke({color:'#53695f',width:2})}),
  secondary: new Style({stroke:new Stroke({color:'#394d50',width:1.3})}),
  minor: new Style({stroke:new Stroke({color:'#293e46',width:1})}),
 }
 /** 河流水系样式。 */
 const water = new Style({stroke:new Stroke({color:'#296c89',width:2.8})})
 /** 海岸线样式。 */
 const coast = new Style({stroke:new Stroke({color:'#458ca0',width:2})})
 /** 按地名类别和名称缓存文字样式，避免每帧重复创建。 */
 const labels = new globalThis.Map<string,Style>()
 return new VectorLayer({
  source,
  extent:transformExtent(offlineBasemap.coverage,'EPSG:4326','EPSG:3857'),
  declutter:true,
  style:(feature,resolution)=>{
   const kind = feature.get('kind')
   const category = String(feature.get('class'))
   if (kind === 'waterway') return water
   if (kind === 'coastline') return coast
   if (kind === 'road') {
    if (/^(motorway|trunk|primary)/.test(category)) return roads.major
    if (resolution > 150) return undefined
    if (category.startsWith('secondary')) return roads.secondary
    return resolution < 65 ? roads.minor : undefined
   }
   if (kind !== 'place') return undefined
   if (category !== 'city' && resolution > 85) return undefined
   const name = String(feature.get('name'))
   if (!name) return undefined
   const key = category + ':' + name
   if (!labels.has(key)) labels.set(key,new Style({text:new Text({text:name,font:category==='city'?'bold 15px sans-serif':'12px sans-serif',fill:new Fill({color:'#b5c9cf'}),stroke:new Stroke({color:'#101d26',width:4})})}))
   return labels.get(key)
  },
 })
}
