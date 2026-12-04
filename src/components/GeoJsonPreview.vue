<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import Map from 'ol/Map'
import View from 'ol/View'
import VectorLayer from 'ol/layer/Vector'
import VectorSource from 'ol/source/Vector'
import GeoJSON from 'ol/format/GeoJSON'
import { Style, Stroke, Fill, Circle } from 'ol/style'

/** 服务端鉴权后返回的 WGS84 FeatureCollection。 */
const props = defineProps<{ collection: Record<string, unknown> }>()
/** 预览画布容器。 */
const container = ref<HTMLDivElement>()
/** 当前地图，卸载时释放事件和画布。 */
let map: Map | undefined
/** 容器尺寸观察器。 */
let observer: ResizeObserver | undefined
/** 预览图层数据源，更新文档时原地替换要素。 */
const source = new VectorSource()
/** 以 WGS84 解析业务几何，并转换到 Web Mercator 展示。 */
const format = new GeoJSON({ dataProjection: 'EPSG:4326', featureProjection: 'EPSG:3857' })
/** 解析要素并适配视野，不对外请求地图瓦片。 */
function render() {
  source.clear()
  source.addFeatures(format.readFeatures(props.collection))
  const extent = source.getExtent()
  if (source.getFeatures().length && extent) map?.getView().fit(extent, { padding: [35, 35, 35, 35], maxZoom: 15 })
}
onMounted(() => {
  map = new Map({ target: container.value, layers: [new VectorLayer({ source, style: new Style({ stroke: new Stroke({ color: '#58cfb7', width: 2 }), fill: new Fill({ color: '#419f8f22' }), image: new Circle({ radius: 5, fill: new Fill({ color: '#f3bd7d' }), stroke: new Stroke({ color: '#102b35', width: 1 }) }) }) })], view: new View({ center: [0, 0], zoom: 10 }), controls: [] })
  render()
  observer = new ResizeObserver(() => { map?.updateSize(); render() })
  if (container.value) observer.observe(container.value)
})
watch(() => props.collection, render)
onBeforeUnmount(() => { observer?.disconnect(); map?.dispose(); source.dispose() })
</script>
<template><div ref="container" class="ops-geo-preview" role="img" aria-label="数据库空间要素视野预览"></div></template>
