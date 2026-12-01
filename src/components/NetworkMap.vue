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
import { statusColors, type Point } from '../domain'
import { layoutToLocal, localToMap, localProjection } from '../map/coordinates'
import { createTiandituLayers, isTiandituKey, type Basemap } from '../map/tianditu'
const props = defineProps<{ points: Point[]; selectedId: string }>()
const emit = defineEmits<{ select: [id: string] }>()
const target = ref<HTMLDivElement>()
const layersOpen = ref(false)
const pipesVisible = ref(true)
const labelsVisible = ref(true)
function initialKey() {
 try { return sessionStorage.getItem('water-tianditu-key') || import.meta.env.VITE_TIANDITU_KEY?.trim() || '' }
 catch { return import.meta.env.VITE_TIANDITU_KEY?.trim() || '' }
}
const activeKey = ref(initialKey())
const basemap = ref<Basemap>(isTiandituKey(activeKey.value) ? 'vector' : 'offline')
const keyInput = ref(activeKey.value)
const keyError = ref('')
const onlineVisible = ref(false)
const mapMessage = ref('')
const mapLoading = ref(false)
const selectedCoordinate = computed(() => {
 const point = props.points.find(item => item.id === props.selectedId)
 return point ? layoutToLocal(point.x, point.y) : undefined
})
const basemapLabel = computed(() => onlineVisible.value ? `天地图 · ${basemap.value === 'imagery' ? '影像' : '矢量'}` : '离线示意底图')
let map: Map | undefined
let observer: ResizeObserver | undefined
let mapTimeout: ReturnType<typeof setTimeout> | undefined
let tileEvents: EventsKey[] = []
let basemapGeneration = 0
const backdrop = new VectorSource()
const backdropLayer = new VectorLayer({source:backdrop})
const onlineLayers = new LayerGroup({layers:[]})
const pipeSource = new VectorSource()
const sensorSource = new VectorSource()
const xy = (x: number, y: number) => localToMap(layoutToLocal(x,y))
const line = (coordinates: number[][]) => new LineString(coordinates.map(item => xy(item[0]!,item[1]!)))
const polygon = (coordinates: number[][]) => new Polygon([coordinates.map(item => xy(item[0]!,item[1]!))])
const pipeLayer = new VectorLayer({source:pipeSource,style:feature => [new Style({stroke:new Stroke({color:'#123c41',width:7})}),new Style({stroke:new Stroke({color:feature.get('trunk')?'#3d8f86':'#286463',width:feature.get('trunk')?2.5:1.5})})]})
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
function buildBackdrop() {
 const features: Feature[]=[]
 const area = new Feature(polygon([[-150,-150],[1150,-150],[1150,1000],[-150,1000],[-150,-150]]))
 area.setStyle(new Style({fill:new Fill({color:'#101d26'})})); features.push(area)
 for(let row=0;row<10;row++) for(let col=0;col<14;col++) {
  const x=col*82-30, y=row*83-20
  if (x>470&&x<560) continue
  const building=new Feature(polygon([[x+8,y+9],[x+66,y+9],[x+66,y+62],[x+8,y+62],[x+8,y+9]]))
  building.setStyle(new Style({fill:new Fill({color:(row+col)%4===0?'#1a2c32':'#17262f'}),stroke:new Stroke({color:'#22343c',width:.6})}));features.push(building)
 }
 const river = new Feature(polygon([[440,-200],[486,-200],[518,100],[554,240],[537,400],[583,580],[650,800],[600,800],[540,600],[492,414],[510,245],[475,110],[440,-200]]))
 river.setStyle(new Style({fill:new Fill({color:'#132f40'}),stroke:new Stroke({color:'#224655',width:1.5})}));features.push(river)
 for(let row=0;row<8;row++) {const road=new Feature(line([[-150,row*104+100],[1100,row*104+100]]));road.setStyle([new Style({stroke:new Stroke({color:'#293a43',width:7})}),new Style({stroke:new Stroke({color:'#1b2a33',width:5})})]);features.push(road)}
 for(let col=0;col<7;col++) {const road=new Feature(line([[col*153+92,-100],[col*153+92,850]]));road.setStyle([new Style({stroke:new Stroke({color:'#2b3b44',width:6})}),new Style({stroke:new Stroke({color:'#1c2a33',width:4})})]);features.push(road)}
 const ring=new Feature(line([[-100,310],[130,250],[380,205],[610,225],[880,340],[1100,470]]));ring.setStyle([new Style({stroke:new Stroke({color:'#3e4e51',width:8})}),new Style({stroke:new Stroke({color:'#26383d',width:5})})]);features.push(ring)
 for(const [name,x,y] of [['西城区',220,220],['北苑区',500,160],['高新区',800,220],['西南片区',220,555],['中心城区',500,500],['东城区',810,540],['澄 江',530,330]] as [string,number,number][]) {const label=new Feature(new PointGeometry(xy(x,y)));label.setStyle(new Style({text:new Text({text:name,font:name==='澄 江'?'italic 13px sans-serif':'14px sans-serif',fill:new Fill({color:name==='澄 江'?'#547b8f':'#536872'}),stroke:new Stroke({color:'#101d26',width:3})})}));features.push(label)}
 backdrop.addFeatures(features)
 for(let row=0;row<6;row++) {const path=Array.from({length:6},(_,col)=>[92+col*153+(row%2?13:0),100+row*104+(col%2?6:0)]);const pipe=new Feature(line(path));pipe.set('trunk',row===2||row===4);pipeSource.addFeature(pipe)}
 for(let col=0;col<6;col++) {const path=Array.from({length:6},(_,row)=>[92+col*153+(row%2?13:0),100+row*104+(col%2?6:0)]);const pipe=new Feature(line(path));pipe.set('trunk',col===1||col===4);pipeSource.addFeature(pipe)}
}
function updateSensors() {sensorSource.clear();sensorSource.addFeatures(props.points.map(point=>{const feature=new Feature(new PointGeometry(xy(point.x,point.y)));feature.setId(point.id);return feature}))}
function fit() {if(!map||!props.points.length)return;map.getView().fit(boundingExtent(props.points.map(point=>xy(point.x,point.y))),{padding:[65,70,65,70],duration:300,maxZoom:15})}
function zoom(delta:number) {const view=map?.getView();if(view)view.animate({zoom:(view.getZoom()??13)+delta,duration:180})}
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
 onlineVisible.value = false
 mapLoading.value = false
}
function updateBasemap() {
 if (!map) return
 clearBasemap()
 mapMessage.value = ''
 if (basemap.value === 'offline') return
 if (!isTiandituKey(activeKey.value)) {
  mapMessage.value = '请在图层设置中填写天地图 Key，当前使用离线示意底图。'
  return
 }
 const generation = basemapGeneration
 const loaded = new Set<number>()
 let failed = false
 mapLoading.value = true
 mapMessage.value = '正在加载天地图；管网和点位均为虚构演示数据。'
 const fail = () => {
  if (generation !== basemapGeneration || failed) return
  failed = true
  clearTimeout(mapTimeout)
  onlineLayers.setVisible(false)
  backdropLayer.setVisible(true)
  onlineVisible.value = false
  mapLoading.value = false
  mapMessage.value = '天地图加载失败，已切回离线底图。请检查 Key、域名授权、配额或网络后重试。'
 }
 const layers = createTiandituLayers(basemap.value, activeKey.value)
 layers.forEach((layer, index) => {
  const source = layer.getSource()!
  tileEvents.push(source.on('tileloadend', () => {
   if (generation !== basemapGeneration || failed) return
   loaded.add(index)
   if (loaded.size === layers.length) {
    clearTimeout(mapTimeout)
    onlineVisible.value = true
    mapLoading.value = false
    backdropLayer.setVisible(false)
    mapMessage.value = ''
   }
  }), source.on('tileloaderror', fail))
  onlineLayers.getLayers().push(layer)
 })
 onlineLayers.setVisible(true)
 mapTimeout = setTimeout(fail, 15000)
}
function applyKey() {
 const value = keyInput.value.trim()
 if (value && !isTiandituKey(value)) { keyError.value = '请输入控制台分配的 32 位 Key。'; return }
 keyError.value = ''
 try { if (value) sessionStorage.setItem('water-tianditu-key', value); else sessionStorage.removeItem('water-tianditu-key') } catch {}
 const same = activeKey.value === value && basemap.value !== 'offline'
 activeKey.value = value
 if (value && basemap.value === 'offline') basemap.value = 'vector'
 if (same) updateBasemap()
}
onMounted(()=>{buildBackdrop();updateSensors();map=new Map({target:target.value,layers:[backdropLayer,onlineLayers,pipeLayer,sensorLayer],view:new View({projection:'EPSG:3857',center:xy(500,350),zoom:13,minZoom:11,maxZoom:18}),controls:[new Attribution({collapsible:false}),new ScaleLine({minWidth:65})]});fit();updateBasemap();map.on('singleclick',event=>{const feature=map?.forEachFeatureAtPixel(event.pixel,item=>item,{layerFilter:layer=>layer===sensorLayer,hitTolerance:10});if(feature?.getId())emit('select',String(feature.getId()))});map.on('pointermove',event=>{if(target.value)target.value.style.cursor=map?.hasFeatureAtPixel(event.pixel,{layerFilter:layer=>layer===sensorLayer,hitTolerance:8})?'pointer':'grab'});observer=new ResizeObserver(()=>{map?.updateSize();fit()});if(target.value)observer.observe(target.value)})
watch([basemap,activeKey],updateBasemap)
watch(()=>props.points,()=>{updateSensors();fit()})
watch(()=>props.selectedId,()=>sensorLayer.changed())
watch(pipesVisible,value=>pipeLayer.setVisible(value))
watch(labelsVisible,()=>sensorLayer.changed())
onBeforeUnmount(()=>{clearBasemap();observer?.disconnect();map?.dispose()})
</script>
<template>
 <div class="network-map">
  <div ref="target" class="map-canvas" role="region" aria-label="可缩放的演示管网地图，点击监测点查看压力"></div>
  <div class="map-caption"><MapPinned :size="14"/><span>{{ basemapLabel }}</span><span class="map-caption-divider"></span><span>虚构管网 · 演示地方坐标</span></div>
  <div class="map-tools"><button title="放大地图" aria-label="放大地图" @click="zoom(1)"><Plus :size="17"/></button><button title="缩小地图" aria-label="缩小地图" @click="zoom(-1)"><Minus :size="17"/></button><span></span><button title="适配全部测点" aria-label="适配全部测点" @click="fit"><LocateFixed :size="17"/></button><button :class="{active:layersOpen}" title="图层设置" aria-label="图层设置" @click="layersOpen=!layersOpen"><Layers :size="17"/></button></div>
  <div v-if="layersOpen" class="layer-popover basemap-popover"><strong>地图图层</strong><label for="basemap-select">底图</label><select id="basemap-select" v-model="basemap"><option value="offline">离线示意底图</option><option value="vector">天地图 · 矢量</option><option value="imagery">天地图 · 影像</option></select><form @submit.prevent="applyKey"><label for="tianditu-key">天地图 Key</label><input id="tianditu-key" v-model="keyInput" type="password" autocomplete="off" spellcheck="false" placeholder="填写控制台申请的 Key"><button type="submit">应用配置 / 重试</button><p v-if="keyError" class="map-key-error" role="alert">{{ keyError }}</p><small>仅本次会话保存。线上底图需要有效 Key 和网络。</small></form><label><input v-model="pipesVisible" type="checkbox">供水管网</label><label><input v-model="labelsVisible" type="checkbox">异常点位标签</label><div class="projection-note">{{ localProjection.name }}<br>E / N，米 · 仅供演示<br><a href="/projections/chengchuan-demo.prj" download>下载演示 .prj</a></div></div>
  <div v-if="mapMessage" class="map-service-message" role="status">{{ mapMessage }}<button v-if="!mapLoading && basemap!=='offline'" @click="layersOpen=true">设置</button></div>
  <div class="map-legend"><span><i class="dot normal"></i>正常</span><span><i class="dot low"></i>低压</span><span><i class="dot high"></i>高压</span><span><i class="dot offline"></i>缺测</span></div>
  <div v-if="selectedCoordinate" class="map-coordinate">{{ selectedId }} · E {{ selectedCoordinate[0].toFixed(1) }} / N {{ selectedCoordinate[1].toFixed(1) }} m</div>
 </div>
</template>

