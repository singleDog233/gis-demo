<script setup lang="ts">
import { computed, ref, watch, onMounted, onBeforeUnmount, defineAsyncComponent } from 'vue'
import { Droplets, LayoutDashboard, MapPinned, Gauge, BellRing, RadioTower, Settings2, ChevronDown, ChevronRight, Search, Maximize2, Minimize2, RotateCcw, ArrowDownToLine, ArrowUpRight, Activity, CircleCheck, X, Check, Wrench, ShieldCheck, SlidersHorizontal, Database, Info, Clock3, CheckCheck } from '@lucide/vue'
/** 地图组件按需加载，降低首屏脚本体积。 */
const NetworkMap = defineAsyncComponent(() => import('./components/NetworkMap.vue'))
/** 压力曲线组件按需加载。 */
const PressureChart = defineAsyncComponent(() => import('./components/PressureChart.vue'))
/** 业务管理工作台按需加载，登录状态仅在该组件内存保留。 */
const OperationsWorkspace = defineAsyncComponent(() => import('./components/OperationsWorkspace.vue'))
import { zones, pipes, networkPoints, dataContext, zoneName, statusLabels, workflowLabels, timeLabel, elapsed, downloadCsv, type Workflow, type Alarm, type Point } from './domain'
import { fetchBootstrap, fetchHistory, saveAlarm, ApiError } from './api'
/** 业务导航定义，id 对应页面内容区。 */
const navItems=[{id:'overview',label:'运行总览',icon:LayoutDashboard},{id:'network',label:'管网一张图',icon:MapPinned},{id:'pressure',label:'压力监测',icon:Gauge},{id:'alarms',label:'告警中心',icon:BellRing},{id:'devices',label:'设备管理',icon:RadioTower},{id:'assets',label:'资产维护',icon:Settings2},{id:'ingest',label:'数据接入',icon:Database},{id:'rules',label:'预警规则',icon:SlidersHorizontal},{id:'scada',label:'SCADA监测',icon:Activity},{id:'gis',label:'GIS图层',icon:MapPinned},{id:'models',label:'水力模型',icon:Droplets},{id:'reports',label:'报表与工单',icon:ArrowDownToLine},{id:'system',label:'账号与审计',icon:ShieldCheck}]
/** 当前业务页面标识。 */
const currentPage=ref('overview')
/** 分区筛选值，all 表示全部分区。 */
const zone=ref('all')
/** 测点编号、设备编号或名称的搜索词。 */
const query=ref('')
/** 测点状态筛选值，all 表示全部状态。 */
const statusFilter=ref('all')
/** 曲线和历史导出的查询跨度，单位小时。 */
const hours=ref(24)
/** 本次 API 返回的测点列表。 */
const points=ref<Point[]>([])
/** 本次 API 返回的告警及处置版本。 */
const alarms=ref<Alarm[]>([])
/** 首屏或刷新请求是否进行中。 */
const loading=ref(true)
/** 数据加载失败提示；失败时不回退到静态业务数据。 */
const loadError=ref('')
/** 告警提交标志，阻止重复点击。 */
const saving=ref(false)
/** 写操作凭证，仅保存在当前组件内存，不持久化到浏览器存储。 */
const writeToken=ref('')
/** 当前选中的测点编号；默认选择演示测点 P013。 */
const selectedId=ref('P013')
/** 短时操作反馈文本。 */
const toast=ref('')
/** 当前打开详情的告警编号，null 表示关闭弹窗。 */
const detailId=ref<string|null>(null)
/** 处置表单中的负责人输入。 */
const ownerInput=ref('')
/** 处置表单中的处理说明输入。 */
const noteInput=ref('')
/** 大屏布局是否开启。 */
const fullscreen=ref(false)
/** 告警规则说明面板是否展开。 */
const rulesOpen=ref(false)
/** 系统数据说明弹窗是否显示。 */
const showInfo=ref(false)
/** 操作反馈的自动关闭计时器。 */
let toastTimer:ReturnType<typeof setTimeout>|undefined
onMounted(()=>{void loadData();document.addEventListener('fullscreenchange',syncFullscreen)})
onBeforeUnmount(()=>{if(toastTimer)clearTimeout(toastTimer);document.removeEventListener('fullscreenchange',syncFullscreen)})
/** 仅按分区筛选的测点。 */
const zonePoints=computed(()=>points.value.filter(point=>zone.value==='all'||point.zoneId===zone.value))
/** 同时满足分区、状态与搜索条件的可见测点。 */
const filteredPoints=computed(()=>zonePoints.value.filter(point=>(statusFilter.value==='all'||point.status===statusFilter.value)&&(!query.value||[point.id,point.deviceId,point.name,zoneName(point.zoneId)].join(' ').toLowerCase().includes(query.value.toLowerCase()))))
/** 可见测点编号集合，用于同步筛选告警。 */
const visibleIds=computed(()=>new Set(filteredPoints.value.map(point=>point.id)))
/** 属于当前可见测点的告警。 */
const visibleAlarms=computed(()=>alarms.value.filter(alarm=>visibleIds.value.has(alarm.pointId)))
/** 当前可见且人工处置尚未关闭的告警。 */
const activeAlarms=computed(()=>visibleAlarms.value.filter(alarm=>alarm.workflow!=='closed'))
/** 筛选结果中压力正常的测点数。 */
const normalCount=computed(()=>filteredPoints.value.filter(point=>point.status==='normal').length)
/** 筛选结果中低压或高压的测点数。 */
const abnormalCount=computed(()=>filteredPoints.value.filter(point=>point.status==='low'||point.status==='high').length)
/** 筛选结果中既非缺测也非无效的测点数。 */
const freshCount=computed(()=>filteredPoints.value.filter(point=>!['offline','invalid'].includes(point.status)).length)
/** 有效测点占比，百分数保留一位小数。 */
const freshRate=computed(()=>filteredPoints.value.length?(freshCount.value/filteredPoints.value.length*100).toFixed(1):'0.0')
/** 当前选中测点，失配时使用列表首项；空列表由模板阻止展示。 */
const selectedPoint=computed(()=>points.value.find(point=>point.id===selectedId.value)??points.value[0]!)
/** 告警详情对应的最新事件对象。 */
const detailAlarm=computed(()=>alarms.value.find(alarm=>alarm.id===detailId.value))
/** 告警详情关联的测点。 */
const detailPoint=computed(()=>points.value.find(point=>point.id===detailAlarm.value?.pointId))
/** 当前导航项的中文标题。 */
const pageTitle=computed(()=>navItems.find(item=>item.id===currentPage.value)?.label??'运行总览')
watch(filteredPoints,value=>{if(value.length&&!value.some(point=>point.id===selectedId.value))selectedId.value=value[0]!.id})
/** 展示短时提示并取消前一条提示的关闭计时器。 */
function notify(text:string){toast.value=text;if(toastTimer)clearTimeout(toastTimer);toastTimer=setTimeout(()=>toast.value='',3200)}
/** 同步地图和列表的选中测点。 */
function selectPoint(id:string){selectedId.value=id}
/** 打开告警详情，将已有负责人和处理说明回填表单。 */
function openAlarm(alarm:Alarm){selectedId.value=alarm.pointId;detailId.value=alarm.id;ownerInput.value=alarm.owner==='未指派'?'':alarm.owner;noteInput.value=alarm.note}
/** 调用版本校验的处置接口；冲突时重新读取告警以便用户复核。 */
async function updateAlarm(workflow:Workflow){
 const alarm=detailAlarm.value
 if(!alarm||saving.value)return
 if(!writeToken.value.trim()){notify('请填写管理员提供的操作凭证');return}
 saving.value=true
 try {
  const result=await saveAlarm(alarm,workflow,ownerInput.value.trim(),noteInput.value.trim(),writeToken.value.trim())
  Object.assign(alarm,result)
  notify('事件'+workflowLabels[workflow]+'，已保存到服务器数据库')
 } catch(error) {
  if(error instanceof ApiError&&error.status===409){const latest=await fetchBootstrap().catch(()=>null);if(latest)alarms.value=latest.alarms}
  notify(error instanceof Error?error.message:'保存失败，请重试')
 } finally {saving.value=false}
}
/** 获取数据库快照并同步共享状态，空值保持缺测语义。 */
async function loadData(){
 loading.value=true;loadError.value=''
 try {
  const result=await fetchBootstrap()
  zones.splice(0,zones.length,...result.zones)
  pipes.splice(0,pipes.length,...result.pipes)
  points.value=result.points.map(point=>({...point,deviceId:point.deviceId??'未绑定',pressure:point.pressure??null,battery:null,sampledAt:point.sampledAt??null,pipeDiameter:point.pipeDiameter??null}))
  networkPoints.splice(0,networkPoints.length,...points.value)
  alarms.value=result.alarms.map(alarm=>({...alarm,value:alarm.value??null,threshold:alarm.threshold??null}))
  Object.assign(dataContext,result.meta);dataContext.revision++
  if(!points.value.some(point=>point.id===selectedId.value))selectedId.value=points.value[0]?.id??''
 } catch(error){loadError.value=error instanceof Error?error.message:'连接数据服务失败'}
 finally{loading.value=false}
}
/** 清空筛选并重新读取数据库，已保存的告警处置不会重置。 */
async function reset(){zone.value='all';query.value='';statusFilter.value='all';detailId.value=null;await loadData();if(!loadError.value)notify('已从服务器重新读取，已保存的告警记录保留')}
/** 导出当前筛选测点，压力单位 MPa、时间显示为北京时间。 */
function exportPoints(){downloadCsv('宁波水务-监测点.csv',[['点位编号','设备编号','点位名称','供水分区','压力(MPa)','状态','采样时间(北京时间)'],...filteredPoints.value.map(point=>[point.id,point.deviceId,point.name,zoneName(point.zoneId),point.pressure,statusLabels[point.status],timeLabel(point.sampledAt,true)])]);notify('监测点数据已导出')}
/** 从后端获取选中测点的历史并导出，缺测值保留为空。 */
async function exportHistory(){if(!filteredPoints.value.length){notify('当前筛选无可导出的测点');return}const point=selectedPoint.value;try{const result=await fetchHistory(point.id,hours.value);downloadCsv(point.id+'-压力历史.csv',[['采样时间(北京时间)','压力(MPa)','数据状态'],...result.samples.map(([time,value])=>[timeLabel(time,true),value,value===null?'缺测':'有效'])]);notify('数据库压力历史已导出')}catch(error){notify(error instanceof Error?error.message:'导出失败')}}
/** 切换大屏布局，并尝试同步浏览器全屏状态。 */
async function toggleFullscreen(){fullscreen.value=!fullscreen.value;try{if(!fullscreen.value&&document.fullscreenElement)await document.exitFullscreen();else if(fullscreen.value&&!document.fullscreenElement)await document.documentElement.requestFullscreen()}catch{notify('已启用大屏布局，可使用浏览器全屏功能')}}
/** 浏览器进入全屏时同步大屏布局状态。 */
function syncFullscreen(){if(document.fullscreenElement)fullscreen.value=true}
watch(currentPage,()=>{statusFilter.value='all'})
/** 处理 Esc 关闭面板和斜杠定位搜索框，输入框内不拦截斜杠。 */
function keyboard(event:KeyboardEvent){if(event.key==='Escape'){fullscreen.value=false;detailId.value=null;rulesOpen.value=false;showInfo.value=false}if(event.key==='/'&&!(event.target instanceof HTMLInputElement)&&!(event.target instanceof HTMLTextAreaElement)){event.preventDefault();document.querySelector<HTMLInputElement>('.search-box input')?.focus()}}
onMounted(()=>document.addEventListener('keydown',keyboard))
onBeforeUnmount(()=>document.removeEventListener('keydown',keyboard))
/** 根据测点编号解析名称，未知编号保留原值。 */
function pointName(id:string){return points.value.find(point=>point.id===id)?.name??id}
const zoneSummary=computed(()=>zones.filter(item=>zone.value==='all'||item.id===zone.value).map(item=>{const members=filteredPoints.value.filter(point=>point.zoneId===item.id);return {...item,total:members.length,normal:members.filter(point=>point.status==='normal').length,abnormal:members.filter(point=>point.status==='low'||point.status==='high').length,offline:members.filter(point=>['offline','invalid'].includes(point.status)).length}}))
</script>
<template>
 <div v-if="loading||loadError" class="api-state" role="status"><h1>宁波水务数据服务</h1><p>{{ loading?'正在读取服务器数据库…':loadError }}</p><button v-if="!loading" class="button" @click="loadData">重新连接</button><small>业务数据由后端提供，连接失败时不展示固定样例数据。</small></div>
 <div v-else class="app-shell" :class="{'screen-mode':fullscreen}">
  <aside class="sidebar">
   <a class="brand" href="#" @click.prevent="currentPage='overview'"><span class="brand-mark"><Droplets :size="23"/></span><span>宁波<span class="brand-en">WATER</span></span></a>
   <div class="workspace-label">城市水务管理平台 <span>DEMO</span></div>
   <div class="nav-section-label">运行管理</div>
   <nav aria-label="主导航"><button v-for="item in navItems" :key="item.id" :aria-label="item.label" :title="item.label" :class="['nav-item',{selected:currentPage===item.id}]" @click="currentPage=item.id"><component :is="item.icon" :size="18"/><span>{{ item.label }}</span><span v-if="item.id==='alarms'" class="nav-count">{{ alarms.filter(alarm=>alarm.workflow!=='closed').length }}</span><ChevronRight v-else-if="currentPage===item.id" :size="14" class="nav-chevron"/></button></nav>
   <div class="sidebar-bottom"><div class="demo-note"><Database :size="17"/><strong>{{ dataContext.mode==='demo'?'数据库演示环境':'在线数据环境' }}</strong><p>数据截至 {{ timeLabel(dataContext.asOf,true) }}<br>示例点位与管网均为虚构</p></div><button class="sidebar-setting" @click="rulesOpen=true"><Settings2 :size="17"/>预警规则说明<ChevronRight :size="13"/></button><div class="user-card"><div class="avatar">调</div><div><strong>调度中心</strong><span>演示操作员</span></div><ShieldCheck :size="17"/></div></div>
  </aside>
  <main class="main-shell">
   <header class="topbar"><div class="breadcrumb">城市水务管理<span>/</span><strong>{{ pageTitle }}</strong></div><div class="topbar-right"><span class="source-status"><i></i>PostgreSQL 数据源</span><span class="header-date">{{ timeLabel(dataContext.asOf,true) }} · 北京时间</span><button class="icon-button" aria-label="查看演示说明" title="演示说明" @click="showInfo=true"><Info :size="18"/></button></div></header>
   <div class="page-body">
    <div class="page-heading"><div><div class="eyebrow">CITY WATER OPERATIONS</div><h1>{{ currentPage==='overview'?'城市供水运行总览':pageTitle }}</h1><p>{{ currentPage==='overview'?'感知每一处压力变化，守护城市供水脉络。':'管网与监测数据联动，让每一次异常都有迹可循。' }}</p></div><div class="heading-actions"><button class="button subtle" title="从服务器重新读取数据" @click="reset"><RotateCcw :size="15"/>刷新数据</button><button class="button" @click="toggleFullscreen"><component :is="fullscreen?Minimize2:Maximize2" :size="15"/>{{ fullscreen?'退出大屏':'大屏模式' }}</button></div></div>
    <div class="filter-bar"><div class="filter-group"><span class="filter-label">监测范围</span><label class="select-wrap"><select v-model="zone" aria-label="选择供水分区"><option value="all">全市供水分区</option><option v-for="item in zones" :key="item.id" :value="item.id">{{ item.name }}</option></select><ChevronDown :size="13"/></label></div><div class="filter-separator"></div><div class="data-time"><Clock3 :size="13"/>数据快照 <strong>{{ timeLabel(dataContext.asOf) }}</strong><span class="static-tag">{{ dataContext.mode==='demo'?'演示快照':'实时查询' }}</span></div><label class="search-box"><Search :size="15"/><input v-model="query" placeholder="搜索点位、设备或分区" aria-label="搜索点位、设备或分区"><button v-if="query" aria-label="清空搜索" @click="query=''"><X :size="13"/></button><kbd>/</kbd></label></div>
    <section class="metrics" aria-label="运行概况">
     <article class="metric-card"><div class="metric-top"><span>受管监测点</span><RadioTower :size="18"/></div><div class="metric-value">{{ filteredPoints.length }}<small>个</small></div><div class="metric-footer"><span class="tiny-line"></span>已绑定 IoT 示例设备<span class="metric-meta">{{ new Set(filteredPoints.map(point=>point.zoneId)).size }} 个分区</span></div></article>
     <article class="metric-card"><div class="metric-top"><span>新鲜有效测点率</span><Activity :size="18" class="mint"/></div><div class="metric-value mint">{{ freshRate }}<small>%</small><span class="mini-bars"><i v-for="item in 14" :key="item" :style="{height:(8+(item*7%18))+'px'}"></i></span></div><div class="metric-footer"><i class="dot normal"></i>{{ freshCount }} 个有效 / {{ filteredPoints.length-freshCount }} 个缺测</div></article>
     <article class="metric-card"><div class="metric-top"><span>当前压力异常</span><Gauge :size="18" class="amber"/></div><div class="metric-value amber">{{ abnormalCount }}<small>处</small></div><div class="metric-footer"><span>低压 {{ filteredPoints.filter(point=>point.status==='low').length }}</span><span class="footer-divider"></span><span>高压 {{ filteredPoints.filter(point=>point.status==='high').length }}</span><button class="metric-link" @click="currentPage='alarms'">查看<ArrowUpRight :size="12"/></button></div></article>
     <article class="metric-card"><div class="metric-top"><span>待处理告警</span><BellRing :size="18" class="coral"/></div><div class="metric-value coral">{{ activeAlarms.length }}<small>条</small><span class="metric-badge">{{ activeAlarms.filter(alarm=>alarm.level==='critical').length }} 条重要</span></div><div class="metric-footer"><span class="alert-indicator"></span>包含已恢复、待关闭事件<button class="metric-link" @click="currentPage='alarms'">处置<ArrowUpRight :size="12"/></button></div></article>
    </section>
    <div v-if="currentPage==='overview'||currentPage==='network'" class="dashboard-grid" :class="{'map-focus':currentPage==='network'}">
     <section class="panel map-panel"><div class="panel-heading"><div><h2><span class="heading-line"></span>供水管网态势</h2><span class="panel-subtitle">PIPE NETWORK OVERVIEW</span></div><div class="map-tabs"><button :class="{active:statusFilter==='all'}" @click="statusFilter='all'">全部点位</button><button :class="{active:statusFilter==='low'}" @click="statusFilter='low'">低压</button><button :class="{active:statusFilter==='high'}" @click="statusFilter='high'">高压</button><button :class="{active:statusFilter==='offline'}" @click="statusFilter='offline'">缺测</button></div></div><NetworkMap :points="filteredPoints" :selected-id="selectedId" @select="selectPoint"/><div class="map-footer"><span><i class="dot normal"></i>{{ filteredPoints.length }} 个展示测点<span class="footer-divider"></span>{{ normalCount }} 个压力正常</span><span><Info :size="12"/>示例测点展示，管线颜色不代表全网压力</span></div><div v-if="!filteredPoints.length" class="map-empty">没有符合条件的监测点</div></section>
     <aside class="right-column"><section class="panel alarm-preview"><div class="panel-heading"><div><h2><span class="heading-line coral-bg"></span>待处理告警<span class="title-count">{{ activeAlarms.length }}</span></h2></div><button class="text-button" @click="currentPage='alarms'">全部<ChevronRight :size="13"/></button></div><div class="alarm-preview-list"><button v-for="alarm in activeAlarms.slice(0,3)" :key="alarm.id" class="alarm-preview-item" @click="openAlarm(alarm)"><span :class="['alarm-severity',alarm.level]"><BellRing :size="14"/></span><span class="alarm-preview-content"><strong>{{ pointName(alarm.pointId) }}<span :class="['small-state',alarm.level]">{{ alarm.signal==='recovered'?'已恢复':alarm.type==='offline'?'缺测':alarm.level==='critical'?'重要':'预警' }}</span></strong><span>{{ alarm.title }}<b>{{ alarm.value===null?'--':alarm.value.toFixed(3)+' MPa' }}</b></span><small>{{ timeLabel(alarm.startedAt) }} · {{ workflowLabels[alarm.workflow] }}<span>{{ elapsed(alarm.startedAt) }}</span></small></span></button><div v-if="!activeAlarms.length" class="empty-state"><CircleCheck :size="26"/><span>当前范围暂无待处理告警</span></div></div></section>
      <section v-if="filteredPoints.length" class="panel pressure-preview"><div class="panel-heading"><h2><span class="heading-line"></span>测点压力趋势</h2><span class="unit-label">MPa</span></div><div class="selected-point"><div><span class="point-code">{{ selectedPoint.id }}</span><strong>{{ selectedPoint.name }}</strong></div><span :class="['status-pill',selectedPoint.status]">{{ statusLabels[selectedPoint.status] }}</span></div><div class="pressure-readout"><strong :class="selectedPoint.status">{{ selectedPoint.pressure?.toFixed(3)??'--' }}</strong><span>MPa</span><div><span>低压阈值 {{ selectedPoint.lowLimit.toFixed(2) }}</span><span>高压阈值 {{ selectedPoint.highLimit.toFixed(2) }}</span></div></div><PressureChart v-if="points.length" :point="selectedPoint" :hours="hours"/><div class="chart-footer"><span><i class="dot" :class="selectedPoint.status"></i>数据库压力记录</span><div class="range-buttons"><button v-for="range in [1,6,24]" :key="range" :class="{active:hours===range}" @click="hours=range">{{ range }}h</button></div></div></section>
     </aside>
     <section class="panel zone-panel"><div class="panel-heading"><h2><span class="heading-line"></span>分区运行状态</h2><span class="panel-hint">点击分区筛选</span></div><div class="zone-cards"><button v-for="item in zoneSummary" :key="item.id" class="zone-card" @click="zone=zone===item.id?'all':item.id"><div><span>{{ item.name }}</span><ChevronRight :size="12"/></div><strong>{{ item.total }}<small>测点</small><span :class="item.abnormal?'amber':item.offline?'muted':'mint'">{{ item.abnormal?'压力异常':item.offline?'存在缺测':'运行正常' }}</span></strong><div class="zone-meter"><i :style="{width:(item.total?item.normal/item.total*100:0)+'%'}"></i><i class="warning-meter" :style="{width:(item.total?item.abnormal/item.total*100:0)+'%'}"></i></div><p>正常 {{ item.normal }}<span>异常 {{ item.abnormal }} · 缺测 {{ item.offline }}</span></p></button></div></section>
    </div>
    <section v-else-if="currentPage==='pressure'" class="panel data-panel"><div class="panel-heading"><h2><span class="heading-line"></span>压力监测与历史</h2><button class="button subtle" @click="exportHistory"><ArrowDownToLine :size="14"/>导出所选曲线</button></div><div class="monitor-layout"><div class="monitor-list"><button v-for="point in filteredPoints" :key="point.id" :class="['monitor-point',{active:point.id===selectedId}]" @click="selectPoint(point.id)"><span><i class="dot" :class="point.status"></i>{{ point.name }}<small>{{ point.id }} · {{ zoneName(point.zoneId) }}</small></span><strong :class="point.status">{{ point.pressure?.toFixed(3)??'--' }}<small> MPa</small></strong></button><div v-if="!filteredPoints.length" class="empty-state">没有符合条件的测点</div></div><div v-if="filteredPoints.length" class="monitor-chart"><div class="large-chart-title"><div><span class="point-code">{{ selectedPoint.id }}</span><h2>{{ selectedPoint.name }}</h2><p>{{ zoneName(selectedPoint.zoneId) }} · {{ selectedPoint.deviceId }}</p></div><div class="range-buttons"><button v-for="range in [1,6,24,168]" :key="range" :class="{active:hours===range}" @click="hours=range">{{ range===168?'7天':range+'小时' }}</button></div></div><div class="pressure-readout large"><strong :class="selectedPoint.status">{{ selectedPoint.pressure?.toFixed(3)??'--' }}</strong><span>MPa</span><span :class="['status-pill',selectedPoint.status]">{{ statusLabels[selectedPoint.status] }}</span></div><PressureChart :point="selectedPoint" :hours="hours"/><div class="chart-explanation"><Info :size="14"/>虚线表示配置阈值，缺测时段断开显示；所有压力值均为演示数据。</div></div></div></section>
    <section v-else-if="currentPage==='alarms'" class="panel data-panel"><div class="panel-heading"><div><h2><span class="heading-line coral-bg"></span>告警事件与处置</h2><span class="panel-subtitle">信号恢复与人工关闭独立记录</span></div><button class="button subtle" @click="rulesOpen=true"><SlidersHorizontal :size="14"/>规则说明</button></div><div class="table-scroll"><table><thead><tr><th>事件 / 测点</th><th>告警类型</th><th>触发值</th><th>发生时间</th><th>信号状态</th><th>处置状态</th><th>负责人</th><th>操作</th></tr></thead><tbody><tr v-for="alarm in visibleAlarms" :key="alarm.id"><td><strong>{{ pointName(alarm.pointId) }}</strong><small>{{ alarm.id }}</small></td><td><span :class="['table-level',alarm.level]"></span>{{ alarm.title }}</td><td class="numeric">{{ alarm.value?.toFixed(3)??'--' }}<small>MPa</small></td><td>{{ timeLabel(alarm.startedAt) }}<small>{{ timeLabel(alarm.startedAt,true) }}</small></td><td><span :class="['status-pill',alarm.signal==='recovered'?'normal':alarm.type==='offline'?'offline':'low']">{{ alarm.signal==='recovered'?'已恢复':'异常持续' }}</span></td><td>{{ workflowLabels[alarm.workflow] }}</td><td>{{ alarm.owner }}</td><td><button class="text-button mint" @click="openAlarm(alarm)">查看处置<ChevronRight :size="13"/></button></td></tr></tbody></table><div v-if="!visibleAlarms.length" class="empty-state">当前筛选下暂无告警</div></div></section>
    <section v-else-if="currentPage==='devices'" class="panel data-panel"><div class="panel-heading"><h2><span class="heading-line"></span>监测设备台账<span class="title-count">{{ filteredPoints.length }}</span></h2><button class="button subtle" @click="exportPoints"><ArrowDownToLine :size="14"/>导出台账</button></div><div class="table-scroll"><table><thead><tr><th>设备 / 测点</th><th>供水分区</th><th>压力</th><th>数据状态</th><th>电量</th><th>最后有效采样</th><th>操作</th></tr></thead><tbody><tr v-for="point in filteredPoints" :key="point.id"><td><strong>{{ point.name }}</strong><small>{{ point.deviceId }} · {{ point.id }}</small></td><td>{{ zoneName(point.zoneId) }}</td><td class="numeric">{{ point.pressure?.toFixed(3)??'--' }}<small>MPa</small></td><td><span :class="['status-pill',point.status]">{{ statusLabels[point.status] }}</span></td><td><span :class="{'amber':point.battery!==null&&point.battery<25}">{{ point.battery===null?'未采集':point.battery+'%' }}</span></td><td>{{ timeLabel(point.sampledAt) }}<small>{{ timeLabel(point.sampledAt,true) }} · 北京时间</small></td><td><button class="text-button mint" @click="selectedId=point.id;currentPage='pressure'">查看趋势<ChevronRight :size="13"/></button></td></tr></tbody></table><div v-if="!filteredPoints.length" class="empty-state">没有符合条件的设备</div></div></section>
    <OperationsWorkspace v-else :module="currentPage" @navigate="currentPage=$event"/>
    <footer class="page-footer"><span><ShieldCheck :size="12"/>宁波水务 · 让城市供水更有序</span><span>{{ dataContext.mode==='demo'?'数据库演示快照':'数据库当前状态' }} {{ timeLabel(dataContext.asOf,true) }} CST <i></i>真实 IoT 尚未接入</span></footer>
   </div>
  </main>
  <Transition name="toast"><div v-if="toast" role="status" class="toast-message"><CircleCheck :size="17"/>{{ toast }}</div></Transition>
  <div v-if="detailAlarm&&detailPoint" class="modal-backdrop" @click.self="detailId=null"><section class="alarm-drawer" role="dialog" aria-modal="true" aria-labelledby="alarm-title" @keydown.esc="detailId=null"><div class="drawer-header"><span class="eyebrow">ALARM WORKSPACE</span><button class="icon-button" aria-label="关闭告警详情" @click="detailId=null"><X :size="20"/></button></div><h2 id="alarm-title">{{ detailAlarm.title }}</h2><p class="drawer-subtitle">{{ detailAlarm.id }} · {{ pointName(detailAlarm.pointId) }}</p><div class="drawer-status"><span :class="['status-pill',detailAlarm.signal==='recovered'?'normal':'low']">{{ detailAlarm.signal==='recovered'?'信号已恢复':'信号仍异常' }}</span><span>{{ workflowLabels[detailAlarm.workflow] }}</span></div><div class="drawer-kpis"><div><span>触发压力</span><strong>{{ detailAlarm.value?.toFixed(3)??'--' }}<small> MPa</small></strong></div><div><span>首次发生</span><strong>{{ timeLabel(detailAlarm.startedAt) }}</strong></div><div><span>所在分区</span><strong>{{ zoneName(detailPoint.zoneId) }}</strong></div></div><PressureChart :point="detailPoint" :hours="1"/><div class="drawer-rule"><Info :size="15"/>{{ detailAlarm.type==='offline'?'未收到新鲜有效压力数据，请检查通信与设备状态。':'当前演示阈值仅用于展示，不作为实际供水运行标准。' }}</div><label class="field-label">负责人<input v-model="ownerInput" :disabled="detailAlarm.workflow==='closed'" placeholder="填写负责人，如：张工" maxlength="30"></label><label class="field-label">处理说明<textarea v-model="noteInput" :disabled="detailAlarm.workflow==='closed'" placeholder="记录核查结果、处理动作或关闭原因" rows="3" maxlength="500"></textarea></label><label v-if="detailAlarm.workflow!=='closed'" class="field-label">操作凭证<input v-model="writeToken" type="password" autocomplete="off" placeholder="填写管理员提供的写入凭证"></label><div class="drawer-actions" :class="{saving}" :inert="saving?true:undefined"><button v-if="detailAlarm.workflow==='pending'" class="button" @click="updateAlarm('acknowledged')"><Check :size="15"/>确认告警</button><button v-if="detailAlarm.workflow==='acknowledged'||detailAlarm.workflow==='processing'" class="button" @click="updateAlarm('processing')"><Wrench :size="15"/>{{ detailAlarm.workflow==='processing'?'保存处理记录':'开始处理' }}</button><button v-if="detailAlarm.signal==='recovered'&&detailAlarm.workflow!=='closed'" class="button primary" @click="updateAlarm('closed')"><CheckCheck :size="15"/>复核并关闭</button><span v-if="detailAlarm.workflow==='closed'" class="mint"><CircleCheck :size="16"/>事件已关闭</span></div><p class="local-note">{{ saving?'正在保存…':'处置记录保存在服务器数据库；操作凭证仅在本页内存保留，刷新后需重新填写。' }}</p></section></div>
  <div v-if="rulesOpen||showInfo" class="modal-backdrop centered" @click.self="rulesOpen=false;showInfo=false"><section class="info-modal" role="dialog" aria-modal="true" aria-labelledby="info-title" @keydown.esc="rulesOpen=false;showInfo=false"><div class="drawer-header"><span class="eyebrow">{{ rulesOpen?'MONITORING RULES':'ABOUT THIS DEMO' }}</span><button class="icon-button" aria-label="关闭说明" @click="rulesOpen=false;showInfo=false"><X :size="20"/></button></div><h2 id="info-title">{{ rulesOpen?'预警规则示例':'关于这份演示' }}</h2><template v-if="rulesOpen"><p>按分区设置阈值，测点可单独覆盖。实际阈值须经运行人员确认。</p><div class="rule-row"><span>低压预警</span><strong>&lt; 0.18 MPa · 持续 120 秒</strong></div><div class="rule-row"><span>高压预警</span><strong>&gt; 0.60 MPa · 持续 60 秒</strong></div><div class="rule-row"><span>恢复迟滞</span><strong>低压 &gt; 0.20 / 高压 &lt; 0.57 MPa</strong></div><div class="rule-row"><span>数据缺失</span><strong>超过 15 分钟无新鲜有效样本</strong></div><p class="info-callout">此处展示默认规则说明；实际阈值与手动计算请进入“预警规则”工作台。持续任务默认关闭，可在实时接入环境启用。恢复不等于关闭。</p></template><template v-else><p>宁波海曙、江北、鄞州、镇海、北仑、奉化六个演示片区，36 个虚构监测点、30 条管线、6 条示例告警。默认显示宁波固定离线底图，可手动切换天地图矢量或影像。片区边界、测点、管网和地方平面坐标系均为演示构造，不代表真实供水设施。</p><div class="rule-row"><span>数据快照</span><strong>{{ timeLabel(dataContext.asOf,true) }} · 北京时间</strong></div><div class="rule-row"><span>可演示功能</span><strong>筛选 / 地图 / 曲线 / 处置 / 导出</strong></div><p class="info-callout">测点、管线、压力曲线和告警通过 Spring Boot 接口读取 PostgreSQL；样本仍为虚构演示数据。告警处置保存到服务器并记录操作。业务工作台已提供 IoT HTTP 接入、规则计算、SCADA 只读遥测、GIS 图层和基础水力工况。现场设备、外部 GeoServer 和正式水力模型仍需提供配置并联调。</p></template></section></div>
 </div>
</template>
