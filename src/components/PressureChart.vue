<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { init, use, type EChartsType } from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent, MarkLineComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { dataContext, timeLabel, statusColors, type Point } from '../domain'
import { fetchHistory } from '../api'
use([LineChart,GridComponent,TooltipComponent,MarkLineComponent,CanvasRenderer])
/** 曲线查询条件。 */
const props=defineProps<{
 /** 当前选中测点，提供编号、状态和压力阈值。 */
 point: Point
 /** 查询跨度，单位小时。 */
 hours: number
}>()
/** ECharts 挂载容器。 */
const container=ref<HTMLDivElement>()
/** 当前曲线实例，卸载时销毁。 */
let chart:EChartsType|undefined
/** 容器尺寸监听器，用于适配大屏布局。 */
let resize:ResizeObserver|undefined
/** 请求代次，阻止较早响应覆盖新测点的曲线。 */
let requestGeneration=0
/** 当前历史请求的取消控制器。 */
let controller:AbortController|undefined
/** 五分钟序列，时间为 Unix 毫秒、压力为 MPa，null 保持断线。 */
const samples=ref<Array<[number,number|null]>>([])
/** 加载中、无有效记录或请求失败提示。 */
const message=ref('')
/** 服务端返回的业务截止时刻，用于确定横轴范围。 */
const asOf=ref(dataContext.asOf)
/** 取消前次请求，读取数据库历史，仅接收最新代次的响应。 */
async function load(){
 const generation=++requestGeneration
 controller?.abort();controller=new AbortController()
 samples.value=[];asOf.value=dataContext.asOf;message.value='正在读取数据库压力历史…';draw()
 try {
  const result=await fetchHistory(props.point.id,props.hours,controller.signal)
  if(generation!==requestGeneration)return
  samples.value=result.samples;asOf.value=result.asOf
  message.value=result.samples.some(pair=>pair[1]!==null)?'':'所选时段无有效压力记录'
  draw()
 }catch(error){if(generation!==requestGeneration)return;message.value=error instanceof Error?error.message:'读取失败，请刷新数据重试'}
}
/** 绘制压力与上下限；connectNulls=false 保留缺测区间。 */
function draw(){if(!chart)return;chart.setOption({animationDuration:350,grid:{left:42,right:16,top:20,bottom:25},tooltip:{trigger:'axis',backgroundColor:'#172b35',borderColor:'#314650',textStyle:{color:'#dce6e9'},valueFormatter:(value:unknown)=>value===null?'缺测':Number(value).toFixed(3)+' MPa'},xAxis:{type:'time',min:Date.parse(asOf.value)-props.hours*3600000,max:Date.parse(asOf.value),axisLine:{lineStyle:{color:'#263943'}},axisTick:{show:false},splitNumber:4,axisLabel:{color:'#758c9a',fontSize:10,formatter:(value:number)=>timeLabel(value)}},yAxis:{type:'value',min:0,max:props.point.status==='high'?.75:.7,splitNumber:4,axisLabel:{color:'#758c9a',fontSize:10,formatter:(value:number)=>value.toFixed(2)},splitLine:{lineStyle:{color:'#22333d',type:'dashed'}}},series:[{name:'实测压力',type:'line',showSymbol:false,connectNulls:false,smooth:.2,data:samples.value,lineStyle:{color:statusColors[props.point.status],width:2},itemStyle:{color:statusColors[props.point.status]},areaStyle:{color:{type:'linear',x:0,y:0,x2:0,y2:1,colorStops:[{offset:0,color:statusColors[props.point.status]+'24'},{offset:1,color:statusColors[props.point.status]+'00'}]}},markLine:{silent:true,symbol:'none',label:{show:false},lineStyle:{type:'dashed',width:1},data:[{yAxis:props.point.lowLimit,lineStyle:{color:'#c38f5a'}},{yAxis:props.point.highLimit,lineStyle:{color:'#ad6470'}}]}}]},true)}
onMounted(()=>{if(!container.value)return;chart=init(container.value);resize=new ResizeObserver(()=>chart?.resize());resize.observe(container.value);void load()})
watch(()=>[props.point.id,props.hours,dataContext.revision],()=>void load())
onBeforeUnmount(()=>{requestGeneration++;controller?.abort();resize?.disconnect();chart?.dispose()})
</script>
<template><div class="pressure-chart-wrap"><p v-if="message" class="chart-message" role="status">{{ message }}</p><div ref="container" class="pressure-chart" role="img" :aria-label="point.name+'最近'+hours+'小时压力曲线，缺测处断开'"></div></div></template>
