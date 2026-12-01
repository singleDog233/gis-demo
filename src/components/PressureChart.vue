<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { init, use, type EChartsType } from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent, MarkLineComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { history, timeLabel, statusColors, type Point } from '../domain'
use([LineChart,GridComponent,TooltipComponent,MarkLineComponent,CanvasRenderer])
const props=defineProps<{point:Point;hours:number}>()
const container=ref<HTMLDivElement>()
let chart:EChartsType|undefined
let resize:ResizeObserver|undefined
function draw(){if(!chart)return;chart.setOption({animationDuration:350,grid:{left:42,right:16,top:20,bottom:25},tooltip:{trigger:'axis',backgroundColor:'#172b35',borderColor:'#314650',textStyle:{color:'#dce6e9'},valueFormatter:(value:unknown)=>value===null?'缺测':Number(value).toFixed(3)+' MPa'},xAxis:{type:'time',min:Date.parse('2026-12-01T02:42:00Z')-props.hours*3600000,max:Date.parse('2026-12-01T02:42:00Z'),axisLine:{lineStyle:{color:'#263943'}},axisTick:{show:false},splitNumber:4,axisLabel:{color:'#758c9a',fontSize:10,formatter:(value:number)=>timeLabel(value)}},yAxis:{type:'value',min:0,max:props.point.status==='high'?.75:.7,splitNumber:4,axisLabel:{color:'#758c9a',fontSize:10,formatter:(value:number)=>value.toFixed(2)},splitLine:{lineStyle:{color:'#22333d',type:'dashed'}}},series:[{name:'实测压力',type:'line',showSymbol:false,connectNulls:false,smooth:.2,data:history(props.point,props.hours),lineStyle:{color:statusColors[props.point.status],width:2},itemStyle:{color:statusColors[props.point.status]},areaStyle:{color:{type:'linear',x:0,y:0,x2:0,y2:1,colorStops:[{offset:0,color:statusColors[props.point.status]+'24'},{offset:1,color:statusColors[props.point.status]+'00'}]}},markLine:{silent:true,symbol:'none',label:{show:false},lineStyle:{type:'dashed',width:1},data:[{yAxis:props.point.lowLimit,lineStyle:{color:'#c38f5a'}},{yAxis:props.point.highLimit,lineStyle:{color:'#ad6470'}}]}}]},true)}
onMounted(()=>{if(!container.value)return;chart=init(container.value);resize=new ResizeObserver(()=>chart?.resize());resize.observe(container.value);draw()})
watch(()=>[props.point,props.hours],draw,{deep:true})
onBeforeUnmount(()=>{resize?.disconnect();chart?.dispose()})
</script>
<template><div ref="container" class="pressure-chart" role="img" :aria-label="point.name+'最近'+hours+'小时压力曲线，缺测处断开'"></div></template>

