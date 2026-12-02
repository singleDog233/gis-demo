<script setup lang="ts">
import { computed, ref, watch, onMounted, onBeforeUnmount } from 'vue'
import Map from 'ol/Map'
import View from 'ol/View'
import Feature from 'ol/Feature'
import VectorLayer from 'ol/layer/Vector'
import VectorSource from 'ol/source/Vector'
import { Point as PointGeometry, LineString, Polygon } from 'ol/geom'
import { Style, Fill, Stroke, Circle as CircleStyle, Text, RegularShape } from 'ol/style'
import LayerGroup from 'ol/layer/Group'
import { Attribution, ScaleLine } from 'ol/control'
import { unByKey } from 'ol/Observable'
import type { EventsKey } from 'ol/events'
import { boundingExtent } from 'ol/extent'
import { Plus, Minus, LocateFixed, Layers, MapPinned } from '@lucide/vue'
import { statusColors, networkPoints, zones, pipes, type Point } from '../domain'
import GeoJSON from 'ol/format/GeoJSON'
import { fromLonLat } from 'ol/proj'
import { mapToLocal, localProjection } from '../map/coordinates'
import { createTiandituLayers, isTiandituKey, type Basemap } from '../map/tianditu'
import { createBasemapHealth, configuredTiandituKey, tiandituSessionKey } from '../map/basemap-health'
import TileState from 'ol/TileState.js'
import { createOfflineLayer, offlineBasemap } from '../map/offline'
/** 地图展示条件，与页面筛选及选中状态保持一致。 */
const props = defineProps<{
 /** 当前筛选后可见的测点。 */
 points: Point[]
 /** 当前选中的测点编号。 */
 selectedId: string
}>()
/** 向父页面发送地图点击选中的测点编号。 */
const emit = defineEmits<{ select: [id: string] }>()
/** OpenLayers 地图挂载容器。 */
const target = ref<HTMLDivElement>()
/** 图层和底图配置面板是否打开。 */
const layersOpen = ref(false)
/** 管网图层是否显示。 */
const pipesVisible = ref(true)
/** 异常点位和选中点位标签是否显示。 */
const labelsVisible = ref(true)
/** 构建时注入的天地图浏览器 Key，供在线底图使用。 */
const defaultKey = import.meta.env.VITE_TIANDITU_KEY?.trim() || ''
/** 读取与当前发布默认值匹配的会话配置，浏览器存储不可用时使用默认值。 */
function initialKey() {
 try { return configuredTiandituKey(defaultKey, sessionStorage) }
 catch { return defaultKey }
}
/** 当前生效的天地图 Key。 */
const activeKey = ref(initialKey())
/** 当前底图模式，默认使用固定离线版。 */
const basemap = ref<Basemap>(offlineBasemap.mode)
/** 本地底图是否成功读取。 */
const offlineReady = ref(false)
/** 本地底图是否读取失败。 */
const offlineFailed = ref(false)
/** 配置面板中的 Key 输入值，应用后才生效。 */
const keyInput = ref(activeKey.value)
/** Key 格式校验提示。 */
const keyError = ref('')
/** 在线基础瓦片是否已可展示。 */
const onlineVisible = ref(false)
/** 底图加载进度或降级提示。 */
const mapMessage = ref('')
/** 当前是否等待在线底图可用。 */
const mapLoading = ref(false)
/** 选中测点换算后的地方平面 E/N 坐标，单位米，仅供演示。 */
const selectedCoordinate = computed(() => {
 const point = props.points.find(item => item.id === props.selectedId)
 return point ? mapToLocal(fromLonLat([point.longitude,point.latitude])) : undefined
})
/** 按实际可用图层生成底图名称。 */
const basemapLabel = computed(() => onlineVisible.value ? `天地图 · ${basemap.value === 'imagery' ? '影像' : '矢量'}` : offlineReady.value ? '宁波离线矢量底图' : '离线示意底图')
/** 地图实例，组件卸载时销毁。 */
let map: Map | undefined
/** 地图容器尺寸监听器。 */
let observer: ResizeObserver | undefined
/** 在线底图加载超时计时器。 */
let mapTimeout: ReturnType<typeof setTimeout> | undefined
/** 在线瓦片事件订阅，切换底图前解除。 */
let tileEvents: EventsKey[] = []
/** 底图加载代次，隔离旧图层迟到事件。 */
let basemapGeneration = 0
/** 演示分区和管网背景要素源。 */
const backdrop = new VectorSource()
/** 基础背景图层。 */
const backdropLayer = new VectorLayer({source:backdrop})
/** 天地图基础瓦片与注记图层组。 */
const onlineLayers = new LayerGroup({layers:[]})
/** 固定版宁波 OSM 离线矢量底图。 */
const offlineLayer = createOfflineLayer()
/** 本地底图成功与失败事件订阅。 */
const offlineEvents = [
 offlineLayer.getSource()!.on('featuresloadend',()=>{
  offlineReady.value = true
  offlineFailed.value = false
  if (basemap.value === 'offline') mapMessage.value = ''
 }),
 offlineLayer.getSource()!.on('featuresloaderror',()=>{
  offlineFailed.value = true
  if (!onlineVisible.value) mapMessage.value = '本地底图读取失败，当前显示管网示意。请刷新页面重试。'
 }),
]
/** 后端管段几何的地图要素源。 */
const pipeSource = new VectorSource()
/** 当前可见测点的地图要素源。 */
const sensorSource = new VectorSource()
/** 将测点 WGS84 经纬度转为地图 EPSG:3857 坐标。 */
const coordinate = (point:Point) => fromLonLat([point.longitude,point.latitude])
/** 解析后端 WGS84 GeoJSON，并投影到 EPSG:3857。 */
const geojson = new GeoJSON({dataProjection:'EPSG:4326',featureProjection:'EPSG:3857'})
/** 供水管网图层，使用叠加描边突出管线。 */
const pipeLayer = new VectorLayer({source:pipeSource,style:feature => [new Style({stroke:new Stroke({color:'#123c41',width:7})}),new Style({stroke:new Stroke({color:feature.get('trunk')?'#3d8f86':'#286463',width:feature.get('trunk')?2.5:1.5})})]})
/** 传感器图层，按状态、选中与标签配置生成样式。 */
const sensorLayer = new VectorLayer({source:sensorSource, zIndex:5,style:feature => {
 const selected = feature.getId() === props.selectedId
 const point = props.points.find(item => item.id === feature.getId())
 if (!point) return undefined
 const color = statusColors[point.status]
 const styles: Style[] = []
 if (selected) styles.push(new Style({image:new CircleStyle({radius:19,fill:new Fill({color:color+'14'}),stroke:new Stroke({color:color+'77',width:1})})}))
 styles.push(new Style({image:point.status==='offline'?new RegularShape({points:4,angle:Math.PI/4,radius:7,fill:new Fill({color:'#17222d'}),stroke:new Stroke({color,width:2})}):new CircleStyle({radius:selected?7:5.5,fill:new Fill({color:selected?color:'#112c2c'}),stroke:new Stroke({color,width:2})}),text:labelsVisible.value && (selected||point.status!=='normal')?new Text({text:selected?point.name+'  '+(point.pressure?.toFixed(3)??'--')+' MPa':point.id,offsetY:-24,font:'12px sans-serif',fill:new Fill({color:'#e1eeed'}),backgroundFill:new Fill({color:'#14232ce8'}),padding:[5,8,5,8]}):undefined}))
 return styles
}})
/** 读取数据库分区边界及管段几何，重建背景和管网要素。 */
function buildBackdrop() {
 backdrop.clear();pipeSource.clear()
 const area = new Feature(new Polygon([[[-20037508,-20037508],[20037508,-20037508],[20037508,20037508],[-20037508,20037508],[-20037508,-20037508]]]))
 area.setStyle(new Style({fill:new Fill({color:'#101d26'})}))
 backdrop.addFeature(area)
 for (const zone of zones) {
  if(!zone.geometry)continue
  const geometry=geojson.readGeometry(zone.geometry) as Polygon
  const boundary=new Feature(geometry)
  boundary.setStyle(new Style({fill:new Fill({color:zone.color+'0c'}),stroke:new Stroke({color:zone.color+'55',width:1,lineDash:[6,5]})}))
  backdrop.addFeature(boundary)
  const label=new Feature(geometry.getInteriorPoint())
  label.setStyle(new Style({text:new Text({text:zone.short+'演示片区',font:'14px sans-serif',fill:new Fill({color:zone.color}),stroke:new Stroke({color:'#101d26',width:3})})}))
  backdrop.addFeature(label)
 }
 for (const segment of pipes) {
  const geometry=geojson.readGeometry(segment.geometry)
  if(!geometry)continue
  const pipe=new Feature(geometry)
  pipe.setId(segment.id);pipe.set('trunk',segment.diameter>=400);pipeSource.addFeature(pipe)
 }
}
/** 根据页面筛选结果重建测点要素，使用业务编号关联点击事件。 */
function updateSensors() {sensorSource.clear();sensorSource.addFeatures(props.points.map(point=>{const feature=new Feature(new PointGeometry(coordinate(point)));feature.setId(point.id);return feature}))}
/** 调整视野以覆盖可见测点，预留页面控件边距。 */
function fit() {if(!map||!props.points.length)return;map.getView().fit(boundingExtent(props.points.map(point=>coordinate(point))),{padding:[65,70,65,70],duration:300,maxZoom:15})}
/** 按指定级数平滑缩放地图。 */
function zoom(delta:number) {const view=map?.getView();if(view)view.animate({zoom:(view.getZoom()??13)+delta,duration:180})}
/** 取消超时与瓦片监听，销毁旧在线源并推进加载代次。 */
function clearBasemap() {
 basemapGeneration++
 clearTimeout(mapTimeout)
 unByKey(tileEvents)
 tileEvents = []
 const previous = onlineLayers.getLayers().getArray().slice()
 onlineLayers.getLayers().clear()
 previous.forEach(layer => { if ('getSource' in layer) (layer as ReturnType<typeof createTiandituLayers>[number]).getSource()?.dispose() })
 onlineLayers.setVisible(false)
 backdropLayer.setVisible(true)
 offlineLayer.setVisible(true)
 onlineVisible.value = false
 mapLoading.value = false
}
/** 切换底图并跟踪基础瓦片及注记健康状态，失败时保留可用背景。 */
function updateBasemap() {
 if (!map) return
 clearBasemap()
 mapMessage.value = ''
 if (basemap.value === 'offline') {
  mapMessage.value = offlineReady.value ? '' : offlineFailed.value ? '本地底图读取失败，当前显示管网示意。请刷新页面重试。' : '正在读取本地离线底图…'
  return
 }
 if (!isTiandituKey(activeKey.value)) {
  mapMessage.value = '请在图层设置中填写天地图 Key，当前使用本地底图。'
  return
 }
 const generation = basemapGeneration
 const health = createBasemapHealth()
 mapLoading.value = true
 mapMessage.value = '正在加载天地图；个别瓦片失败时会尝试备用节点。'
 const refreshHealth = () => {
  if (generation !== basemapGeneration) return
  const state = health.status()
  onlineVisible.value = state === 'ready' || state === 'partial'
  backdropLayer.setVisible(!onlineVisible.value)
  offlineLayer.setVisible(!onlineVisible.value)
  mapLoading.value = state === 'loading'
  if (state === 'ready') {
   clearTimeout(mapTimeout)
   mapMessage.value = ''
  } else if (state === 'partial') {
   mapMessage.value = '地图已显示，部分瓦片或中文注记暂未加载；可重试在线地图。'
  } else if (state === 'offline') {
   mapMessage.value = '暂时无法加载天地图，已切换本地底图。可重试，或恢复系统默认 Key 后再试。'
  }
 }
 const layers = createTiandituLayers(basemap.value, activeKey.value)
 layers.forEach((layer, index) => {
  const source = layer.getSource()!
  tileEvents.push(source.on('tileloadend', event => {
   if (event.tile.getState() !== TileState.LOADED) return
   health.loaded(index)
   refreshHealth()
  }), source.on('tileloaderror', () => {
   health.failed(index)
   refreshHealth()
  }))
  onlineLayers.getLayers().push(layer)
 })
 onlineLayers.setVisible(true)
 mapTimeout = setTimeout(() => { health.expire(); refreshHealth() }, 30000)
}

/** 校验并应用手工 Key，会话配置附带默认值以避免跨发布误覆盖。 */
function applyKey() {
 const value = keyInput.value.trim()
 if (value && !isTiandituKey(value)) { keyError.value = '请输入控制台分配的 32 位 Key。'; return }
 keyError.value = ''
 try {
  sessionStorage.removeItem('water-tianditu-key')
  if (value) sessionStorage.setItem(tiandituSessionKey, JSON.stringify({key:value,defaultKey}))
  else sessionStorage.removeItem(tiandituSessionKey)
 } catch {}
 const same = activeKey.value === value && basemap.value !== 'offline'
 activeKey.value = value
 if (value && basemap.value === 'offline') basemap.value = 'vector'
 if (same) updateBasemap()
}
/** 清除会话覆盖并恢复本次发布的默认 Key，必要时重试在线底图。 */
function restoreDefaultKey() {
 try { sessionStorage.removeItem(tiandituSessionKey); sessionStorage.removeItem('water-tianditu-key') } catch {}
 const same = activeKey.value === defaultKey && basemap.value === 'vector'
 activeKey.value = defaultKey
 keyInput.value = defaultKey
 keyError.value = ''
 basemap.value = isTiandituKey(defaultKey) ? 'vector' : 'offline'
 if (same) updateBasemap()
}
onMounted(()=>{buildBackdrop();updateSensors();map=new Map({target:target.value,layers:[backdropLayer,offlineLayer,onlineLayers,pipeLayer,sensorLayer],view:new View({projection:'EPSG:3857',center:fromLonLat([121.55,29.86]),zoom:10,minZoom:8,maxZoom:18}),controls:[new Attribution({collapsible:false}),new ScaleLine({minWidth:65})]});fit();updateBasemap();map.on('singleclick',event=>{const feature=map?.forEachFeatureAtPixel(event.pixel,item=>item,{layerFilter:layer=>layer===sensorLayer,hitTolerance:10});if(feature?.getId())emit('select',String(feature.getId()))});map.on('pointermove',event=>{if(target.value)target.value.style.cursor=map?.hasFeatureAtPixel(event.pixel,{layerFilter:layer=>layer===sensorLayer,hitTolerance:8})?'pointer':'grab'});observer=new ResizeObserver(()=>{map?.updateSize();fit()});if(target.value)observer.observe(target.value)})
watch([basemap,activeKey],updateBasemap)
watch([networkPoints,pipes,zones],()=>{buildBackdrop();fit()},{deep:true})
watch(()=>props.points,()=>{updateSensors();fit()})
watch(()=>props.selectedId,()=>sensorLayer.changed())
watch(pipesVisible,value=>pipeLayer.setVisible(value))
watch(labelsVisible,()=>sensorLayer.changed())
onBeforeUnmount(()=>{clearBasemap();unByKey(offlineEvents);observer?.disconnect();map?.dispose();offlineLayer.getSource()?.dispose()})
</script>
<template>
 <div class="network-map">
  <div ref="target" class="map-canvas" role="region" aria-label="宁波市六片区演示管网地图，点击监测点查看压力"></div>
  <div class="map-caption"><MapPinned :size="14"/><span>{{ basemapLabel }}</span><span class="map-caption-divider"></span><span>宁波市域 · 虚构管网 / 测点</span></div>
  <div class="map-tools"><button title="放大地图" aria-label="放大地图" @click="zoom(1)"><Plus :size="17"/></button><button title="缩小地图" aria-label="缩小地图" @click="zoom(-1)"><Minus :size="17"/></button><span></span><button title="适配全部测点" aria-label="适配全部测点" @click="fit"><LocateFixed :size="17"/></button><button :class="{active:layersOpen}" title="图层设置" aria-label="图层设置" @click="layersOpen=!layersOpen"><Layers :size="17"/></button></div>
  <div v-if="layersOpen" class="layer-popover basemap-popover"><strong>地图图层</strong><label for="basemap-select">底图</label><select id="basemap-select" v-model="basemap"><option value="offline">宁波离线矢量底图（固定版）</option><option value="vector">天地图 · 矢量</option><option value="imagery">天地图 · 影像</option></select><small>默认使用本地底图，不自动更新。覆盖宁波演示测点范围，道路 / 水系 / 地名；在线选项会调用天地图。</small><form @submit.prevent="applyKey"><label for="tianditu-key">天地图 Key</label><input id="tianditu-key" v-model="keyInput" type="password" autocomplete="off" spellcheck="false" placeholder="填写控制台申请的 Key"><button type="submit">应用配置 / 重试</button><button v-if="defaultKey" type="button" @click="restoreDefaultKey">恢复系统默认 Key</button><p v-if="keyError" class="map-key-error" role="alert">{{ keyError }}</p><small>当前使用：{{ activeKey===defaultKey?'系统默认':'本次会话配置' }}。手工配置仅在当前发布配置未变化时保留。</small></form><label><input v-model="pipesVisible" type="checkbox">供水管网</label><label><input v-model="labelsVisible" type="checkbox">异常点位标签</label><div class="projection-note">{{ localProjection.name }}<br>E / N，米 · 仅供演示<br><a href="/projections/ningbo-demo.prj" download>下载演示 .prj</a></div></div>
  <div v-if="mapMessage" class="map-service-message" role="status">{{ mapMessage }}<button v-if="!mapLoading && basemap!=='offline'" @click="updateBasemap">重试在线地图</button><button v-if="!mapLoading" @click="layersOpen=true">设置</button></div>
  <div class="map-legend"><span><i class="dot normal"></i>正常</span><span><i class="dot low"></i>低压</span><span><i class="dot high"></i>高压</span><span><i class="dot offline"></i>缺测</span></div>
  <div v-if="selectedCoordinate" class="map-coordinate">{{ selectedId }} · E {{ selectedCoordinate[0].toFixed(1) }} / N {{ selectedCoordinate[1].toFixed(1) }} m</div>
 </div>
</template>
