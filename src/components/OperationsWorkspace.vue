<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { operations, downloadJson, type Workspace, type CatalogEntry } from '../operations'
import { downloadCsv, timeLabel } from '../domain'
import { ApiError } from '../api'
import GeoJsonPreview from './GeoJsonPreview.vue'

/** 初始工作台模块，由主导航切换。 */
const props = defineProps<{ module: string }>()
/** 同步工作台分页与主导航，保持页面标题和选中项一致。 */
const emit = defineEmits<{ navigate: [module: string] }>()
/** 当前身份认证凭证，仅保存在组件内存。 */
const token = ref('')
/** 账号登录表单。 */
const credentials = ref({ username: '', password: '' })
/** 全部已授权业务数据。 */
const workspace = ref<Workspace>()
/** 请求与写入过程标识，所有动作串行防止重复提交。 */
const busy = ref(false)
/** 操作反馈文本，不输出凭证。 */
const message = ref('')
/** 最近一次操作是否失败，用于可访问提示样式。 */
const failed = ref(false)
/** 当前业务子模块。 */
const section = ref(props.module)
/** 资产子类：点、管段和设备。 */
const assetTab = ref('points')
/** 当前编辑对象，保存旧版本用于并发检查。 */
const editing = ref<{ kind: string; id: string; zoneId?: string; version?: number }>()
/** 表单字段，模型复杂拓扑使用 JSON 文本单独编辑。 */
const form = ref<Record<string, any>>({})
/** 水力模型节点和管段的可编辑输入。 */
const topology = ref('')
/** 地图视野查询条件，默认覆盖宁波演示区域。 */
const bbox = ref('121.25,29.55,122.05,30.10')
/** GeoJSON 或水力结果预览。 */
const preview = ref<unknown>()
/** 计算结果节点，以表格展示计算压力、实测和偏差，原始 JSON 供下载复核。 */
const resultNodes = computed<Record<string, any>[]>(() => (preview.value as any)?.result?.nodes ?? [])
/** 当前预览中的 SCADA 遥测历史。 */
const resultSamples = computed<Record<string, any>[]>(() => (preview.value as any)?.samples ?? [])
/** 当前 GeoJSON 预览，必须是服务端返回的要素集合。 */
const featurePreview = computed<Record<string, unknown> | undefined>(() => (preview.value as any)?.type === 'FeatureCollection' ? preview.value as Record<string, unknown> : undefined)
/** 可选 WMS 图片地址，仅用户点击预览后加载。 */
const wmsPreview = ref('')
/** 小批量资产导入文档，坐标必须为 WGS84 经纬度。 */
const geojsonImport = ref(JSON.stringify({ type: 'FeatureCollection', features: [{ type: 'Feature', id: 'NEW-POINT-001', properties: { name: '新增演示测点', zoneId: '' }, geometry: { type: 'Point', coordinates: [121.55, 29.86] } }] }, null, 2))
/** IoT 请求编辑器，报文可改为真实接口样例。 */
const iotText = ref('')
/** SCADA 只读采样表单。 */
const scadaForm = ref({ source: 'demo-scada', eventId: '', tagId: '', value: 0.32, quality: 'GOOD', sampledAt: '' })
/** 新设备有效期绑定表单。 */
const binding = ref({ source: 'demo-iot', deviceId: '', pointId: '', validFrom: '2026-12-01T00:00:00Z' })
/** 是否结束原绑定后转移设备，转移时必须使用当前或未来时刻。 */
const transferBinding = ref(false)
/** 报表查询范围，使用北京时间显示的整点输入。 */
const reportRange = ref({ start: '2026-11-30T11:00', end: '2026-12-01T11:00' })
/** 最近查询的报表数据。 */
const reports = ref<Record<string, any>[]>([])
/** 告警处置说明，按事件单独保存在内存。 */
const alarmNotes = ref<Record<string, string>>({})
/** 新建账号表单。 */
const user = ref({ username: '', displayName: '', password: '', role: 'viewer', zones: [] as string[] })
/** 水力任务工况：倍率无量纲、水源水头单位米。 */
const scenario = ref({ demandScale: 1, supplyHead: 50 })
/** 当前规则计算时刻，空值使用演示业务快照。 */
const evaluateAt = ref('')
/** 工作台导航与说明。 */
const sections = [
  { id: 'assets', name: '资产维护', note: '维护测点、管段与设备绑定；所有更改保存在数据库并检查版本。' },
  { id: 'ingest', name: '数据接入', note: 'HTTP 适配：原始报文 → 幂等接收 → 单位和质量清洗 → 规则计算。' },
  { id: 'rules', name: '预警规则', note: '压力持续证据、恢复迟滞与缺测判断；重复执行不会重复创建活动事件。' },
  { id: 'scada', name: 'SCADA', note: '虚构泵站与标签，可接收只读遥测并查询历史，不提供泵阀控制。' },
  { id: 'gis', name: 'GIS 图层', note: 'PostGIS 视野查询及 GeoServer WMS 配置；外部服务需部署并允许浏览器访问。' },
  { id: 'models', name: '水力模型', note: '单水源树状稳态计算，保存模型版本、工况与实测偏差；参数未校核。' },
  { id: 'reports', name: '统计报表', note: '按小时明细汇总压力和异常样本数；工单与站内通知可独立流转。' },
  { id: 'system', name: '账号与审计', note: '账号、角色和分区范围在服务端校验；无内置默认密码。' },
]
/** 当前模块说明。 */
const current = computed(() => sections.find(item => item.id === section.value) ?? sections[0]!)
/** 管理员可操作配置和接入。 */
const isAdmin = computed(() => workspace.value?.actor.role === 'admin')
/** 操作员及管理员可执行模型、维护工单。 */
const canOperate = computed(() => ['admin', 'operator'].includes(workspace.value?.actor.role ?? ''))
/** 各种台账在编辑弹窗中需要的字段定义。 */
const fields: Record<string, Array<[string, string, string]>> = {
  points: [['name', '测点名称', 'text'], ['longitude', '经度 WGS84', 'number'], ['latitude', '纬度 WGS84', 'number'], ['enabled', '启用测点', 'checkbox']],
  pipes: [['diameter', '口径 mm', 'number'], ['material', '管材', 'text']],
  device: [['name', '设备名称', 'text'], ['pointId', '关联测点', 'text'], ['source', '采集来源', 'text'], ['protocol', '协议', 'text'], ['enabled', '启用设备', 'checkbox']],
  station: [['name', '站点名称', 'text'], ['adapter', '只读适配器', 'text'], ['enabled', '启用站点', 'checkbox']],
  tag: [['name', '标签名称', 'text'], ['stationId', '站点编号', 'text'], ['pointId', '关联测点（可选）', 'text'], ['unit', '单位', 'text'], ['enabled', '启用标签', 'checkbox']],
  layer: [['name', '图层名称', 'text'], ['service', '服务类型 local / wms', 'text'], ['typeName', '图层名 / 工作区:图层', 'text'], ['url', 'WMS 服务地址', 'text'], ['enabled', '启用图层', 'checkbox']],
  model: [['name', '模型名称', 'text'], ['supplyHead', '默认水源水头 m', 'number']],
  rules: [['threshold', '触发阈值 MPa（缺测为秒）', 'number'], ['recovery', '恢复压力 MPa', 'number'], ['durationSeconds', '持续秒数', 'number'], ['enabled', '启用规则', 'checkbox']],
  workorder: [['name', '工单标题', 'text'], ['alarmId', '关联告警编号', 'text'], ['owner', '负责人', 'text'], ['status', '状态 open / assigned / working / done', 'text'], ['note', '处置说明', 'text']],
}
/** 取出已授权业务列表，缺失时显示空态。 */
function rows(key: string): Record<string, any>[] { return (workspace.value?.[key] as Record<string, any>[]) ?? [] }
/** 解析分区显示名称。 */
function zoneName(id?: string): string { return workspace.value?.zones.find(zone => zone.id === id)?.name ?? '公共 / 全市' }
/** 带错误处理的统一操作入口，认证失效后清理工作台。 */
async function action(task: () => Promise<unknown>, success = '操作完成', refresh = true) {
  if (busy.value) return
  busy.value = true; failed.value = false; message.value = ''
  try { const result = await task(); if (refresh && token.value) await load(); message.value = success; return result }
  catch (error) { failed.value = true; message.value = error instanceof Error ? error.message : '请求失败'; if (error instanceof ApiError && error.status === 401) { workspace.value = undefined; token.value = '' } }
  finally { busy.value = false }
}
/** 重新读取服务器工作台数据；保持未保存表单不变。 */
async function load() {
  workspace.value = await operations<Workspace>('/workspace', token.value)
  if (!iotText.value) iotText.value = JSON.stringify({ source: 'demo-iot', eventId: 'review-' + Date.now(), payload: { deviceId: rows('device')[0]?.id ?? 'PRS-0001', metric: 'pressure', value: 320, unit: 'kPa', quality: 'GOOD', sampledAt: new Date().toISOString() } }, null, 2)
  if (!scadaForm.value.tagId) scadaForm.value.tagId = rows('tag')[0]?.id ?? ''
  if (!scadaForm.value.sampledAt) scadaForm.value.sampledAt = workspace.value.asOf
  if (!scadaForm.value.eventId) scadaForm.value.eventId = 'scada-' + Date.now()
}
/** 账号密码换取限时会话，密码提交后立即清空。 */
async function login() { await action(async () => { const result = await operations<{ token: string }>('/auth/login', '', 'POST', credentials.value); token.value = result.token; credentials.value.password = ''; await load() }, '登录成功', false) }
/** 使用已有部署凭证进入，方便初始化首个正式账号。 */
async function connect() { await action(load, '身份校验通过', false) }
/** 注销会话并清除所有内存中的业务数据和凭证。 */
async function logout() { await action(async () => { await operations('/auth/logout', token.value, 'POST'); workspace.value = undefined; token.value = ''; editing.value = undefined; preview.value = undefined }, '已退出', false) }
/** 打开资产或台账表单，保留原始乐观锁版本。 */
function edit(kind: string, row?: Record<string, any>) {
  editing.value = { kind, id: row?.id ?? '', zoneId: row?.zoneId ?? workspace.value?.zones[0]?.id, version: row?.version }
  const defaults: Record<string, any> = {
    device: { name: '', pointId: rows('points')[0]?.id ?? '', source: 'demo-iot', protocol: 'HTTP', enabled: true },
    station: { name: '', adapter: 'http-readonly', enabled: true },
    tag: { name: '', stationId: rows('station')[0]?.id ?? '', pointId: '', unit: 'MPa', enabled: true },
    layer: { name: '', service: 'local', typeName: 'points', url: '', enabled: true },
    workorder: { name: '', alarmId: '', owner: '', status: 'open', note: '' },
    model: { name: '', supplyHead: 50, nodes: [], links: [] },
  }
  form.value = JSON.parse(JSON.stringify(row?.data ?? row ?? defaults[kind] ?? {}))
  if (kind === 'model') topology.value = JSON.stringify({ nodes: form.value.nodes, links: form.value.links }, null, 2)
}
/** 将表单交给后端类型校验，保存成功后刷新并关闭弹窗。 */
async function save() {
  if (!editing.value) return
  const item = editing.value
  await action(async () => {
    let body = { ...form.value }
    if (item.kind === 'model') body = { ...body, ...JSON.parse(topology.value) }
    if (['points', 'pipes', 'rules'].includes(item.kind)) await operations('/' + (item.kind === 'rules' ? 'rules' : 'assets/' + item.kind) + '/' + encodeURIComponent(item.id), token.value, 'PATCH', { ...body, version: item.version })
    else await operations('/catalog/' + item.kind + '/' + encodeURIComponent(item.id), token.value, 'PUT', { zoneId: item.zoneId || null, data: body, ...(item.version === undefined ? {} : { version: item.version }) })
    editing.value = undefined
  }, '已保存到数据库')
}
/** 原样提交编辑后的 IoT JSON，展示清洗与规则执行结果。 */
async function sendIot() { await action(async () => { preview.value = await operations('/iot/messages', token.value, 'POST', JSON.parse(iotText.value)) }, '接收完成；请查看处理状态，invalid / waiting_mapping 不代表清洗成功') }
/** 手动执行预警，可指定业务截止时刻以复核历史证据。 */
async function evaluateRules() { await action(async () => { preview.value = await operations('/rules/evaluate', token.value, 'POST', evaluateAt.value ? { asOf: evaluateAt.value } : {}) }, '规则计算完成') }
/** 提交只读 SCADA 数据，不向现场设备写入指令。 */
async function sendScada() { await action(async () => { preview.value = await operations('/scada/samples', token.value, 'POST', scadaForm.value); scadaForm.value.eventId = 'scada-' + Date.now() }, 'SCADA 遥测已保存') }
/** 用当前认证账号逐步处置新旧告警，信号恢复后才允许关闭。 */
async function changeAlarm(row: Record<string, any>, workflow: string) {
  await action(async () => { await operations('/alarms/' + encodeURIComponent(row.id) + '/workflow', token.value, 'PATCH', { workflow, version: row.version, owner: workspace.value?.actor.username, note: alarmNotes.value[row.id] ?? '' }) }, '告警处置已保存并审计')
}
/** 查询后端标签历史。 */
async function scadaHistory(id: string) { await action(async () => { preview.value = await operations('/scada/tags/' + encodeURIComponent(id) + '/history?hours=24', token.value) }, '已读取标签历史', false) }
/** 查询本地视野要素或生成用户选择的 WMS 预览。 */
async function mapQuery(row: CatalogEntry) {
  await action(async () => {
    if (row.data.service === 'local') { preview.value = await operations('/gis/features?layer=' + encodeURIComponent(row.id) + '&bbox=' + encodeURIComponent(bbox.value), token.value); wmsPreview.value = '' }
    else { const result = await operations<{ url: string }>('/gis/layers/' + encodeURIComponent(row.id) + '/wms?bbox=' + encodeURIComponent(bbox.value), token.value); wmsPreview.value = result.url; preview.value = result }
  }, '已读取地图查询配置', false)
}
/** 提交模型工况并预览持久化结果。 */
async function runModel(row: CatalogEntry) { await action(async () => { preview.value = await operations('/models/' + encodeURIComponent(row.id) + '/tasks', token.value, 'POST', scenario.value) }, '计算任务已记录，请检查 completed / failed 状态') }
/** 查询小时统计报表，浏览器输入按北京时间解释。 */
async function report() { await action(async () => { const start = new Date(reportRange.value.start + ':00+08:00').toISOString(), end = new Date(reportRange.value.end + ':00+08:00').toISOString(); const result = await operations<{ rows: Record<string, any>[] }>('/reports/pressure?start=' + encodeURIComponent(start) + '&end=' + encodeURIComponent(end), token.value); reports.value = result.rows }, '报表已生成', false) }
/** 导出已查询的分区报表。 */
function exportReport() { downloadCsv('分区压力报表.csv', [['分区', '样本数', '最小MPa', '最大MPa', '平均MPa', '低压样本', '高压样本'], ...reports.value.map(row => [row.name, row.samples, row.minMpa, row.maxMpa, row.avgMpa, row.lowSamples, row.highSamples])]) }
/** 新建账号；权限范围由服务器再次校验。 */
async function createUser() { await action(async () => { await operations('/users', token.value, 'POST', user.value); user.value.password = '' }, '账号已创建') }
watch(() => props.module, value => { section.value = value; editing.value = undefined; preview.value = undefined })
watch(section, value => { emit('navigate', value); editing.value = undefined; preview.value = undefined; wmsPreview.value = ''; message.value = '' })
</script>

<template>
<section class="ops-shell">
  <div class="ops-header"><div><span class="eyebrow">OPERATIONS WORKSPACE</span><h2>{{ current.name }}</h2><p>{{ current.note }}</p></div><div v-if="workspace" class="ops-actions"><span>{{ workspace.actor.username }} · {{ workspace.actor.role }}</span><button class="button" :disabled="busy" @click="action(load, '已刷新', false)">刷新</button><button class="button subtle" :disabled="busy" @click="logout">退出</button></div></div>
  <div v-if="!workspace" class="ops-login panel">
    <div><h3>业务工作台登录</h3><p>账号会话只保存在本页内存；初次使用可通过既有部署凭证进入“账号与审计”，创建管理员和操作员。</p><form @submit.prevent="login"><label>账号<input v-model="credentials.username" autocomplete="username" required maxlength="50"></label><label>密码<input v-model="credentials.password" type="password" autocomplete="current-password" required maxlength="128"></label><button class="button primary" :disabled="busy">账号登录</button></form></div>
    <form @submit.prevent="connect"><h3>部署凭证入口</h3><p>沿用服务器当前的操作凭证；不会写入浏览器持久存储。</p><label>操作凭证<input v-model="token" type="password" autocomplete="off" required></label><button class="button" :disabled="busy">校验并进入</button></form>
  </div>
  <template v-else>
    <nav class="ops-tabs" aria-label="业务模块"><button v-for="item in sections" :key="item.id" :class="{active: section === item.id}" @click="section = item.id">{{ item.name }}</button></nav>
    <p class="ops-context">业务快照 {{ timeLabel(workspace.asOf, true) }} 北京时间 · 配置和操作实时保存 · 分区范围 {{ workspace.actor.zones.length ? workspace.actor.zones.join(' / ') : '全市' }}</p>
    <div v-if="section === 'assets'" class="panel ops-panel">
      <div class="ops-actions"><button v-for="item in [{id:'points',name:'监测点'},{id:'pipes',name:'管段'},{id:'device',name:'设备台账'}]" :key="item.id" class="button" :class="{primary:assetTab === item.id}" @click="assetTab = item.id">{{ item.name }}</button><button v-if="isAdmin && assetTab === 'device'" class="button" @click="edit('device')">新增设备</button></div>
      <div class="table-scroll"><table><thead><tr><th>编号 / 名称</th><th>供水分区</th><th>配置</th><th>版本</th><th>操作</th></tr></thead><tbody><tr v-for="row in rows(assetTab)" :key="row.id"><td><strong>{{ row.name ?? row.data?.name }}</strong><small>{{ row.id }}</small></td><td>{{ zoneName(row.zoneId) }}</td><td>{{ assetTab === 'points' ? row.longitude + ', ' + row.latitude : assetTab === 'pipes' ? row.diameter + ' mm · ' + row.material : row.data?.protocol + ' · ' + row.data?.pointId }}</td><td>{{ row.version }}</td><td><button v-if="isAdmin" class="text-button mint" @click="edit(assetTab,row)">编辑</button><span v-else>只读</span></td></tr></tbody></table><p v-if="!rows(assetTab).length" class="empty-state">暂无资产</p></div>
      <form v-if="isAdmin" class="ops-inline" @submit.prevent="action(() => operations(transferBinding ? '/bindings/transfer' : '/bindings', token, 'POST', binding), '绑定已登记')"><h3>设备有效期绑定</h3><label>已有设备转移<input v-model="transferBinding" type="checkbox" @change="binding.validFrom = transferBinding ? new Date(Date.now()+60000).toISOString() : '2026-12-01T00:00:00Z'"></label><label>来源<input v-model="binding.source" required></label><label>设备编号<input v-model="binding.deviceId" required></label><label>测点<select v-model="binding.pointId" required><option value="">选择测点</option><option v-for="point in rows('points')" :key="point.id" :value="point.id">{{ point.id }} · {{ point.name }}</option></select></label><label>生效时间（含时区）<input v-model="binding.validFrom" required></label><button class="button" :disabled="busy">登记绑定</button></form>
    </div>
    <div v-else-if="section === 'ingest'" class="ops-grid"><section class="panel ops-panel"><h3>IoT HTTP 报文接收</h3><p>POST /api/ops/iot/messages · 同一来源 + 事件号幂等，内容冲突返回 409。接收时刻由服务器生成。</p><textarea v-model="iotText" class="ops-json" rows="17" aria-label="IoT 报文 JSON"></textarea><div class="ops-actions"><button v-if="isAdmin" class="button primary" :disabled="busy" @click="sendIot">提交并清洗</button><button v-if="isAdmin" class="button" :disabled="busy" @click="action(() => operations('/iot/retry', token, 'POST'), '重试完成')">重试等待映射</button></div><p>新数据按接收时刻清洗；固定演示快照不会自动移动到今天。可在规则页按当前时刻计算，或在服务器启用 live 模式。</p></section><section class="panel ops-panel"><h3>最近接入记录</h3><p v-if="!isAdmin">接入原始记录仅管理员可见。</p><div class="table-scroll"><table><thead><tr><th>事件 / 设备</th><th>处理状态</th><th>原因</th></tr></thead><tbody><tr v-for="row in rows('messages')" :key="row.source+row.eventId"><td>{{ row.eventId }}<small>{{ row.deviceId }} · {{ row.source }}</small></td><td>{{ row.status }}</td><td>{{ row.error ?? '—' }}</td></tr></tbody></table></div></section></div>
    <section v-else-if="section === 'rules'" class="panel ops-panel"><div class="ops-actions"><h3>测点预警配置</h3><input v-model="evaluateAt" aria-label="规则截止时刻" placeholder="截止时刻（含时区），留空用业务快照"><button v-if="isAdmin" class="button primary" :disabled="busy" @click="evaluateRules">执行规则</button></div><p>已有活动事件恢复前不能改动规则。压力异常必须有连续有效样本证据；缺测和无效数据不会自动恢复压力告警。</p><div class="table-scroll"><table><thead><tr><th>规则 / 测点</th><th>类型</th><th>阈值 / 恢复</th><th>持续秒数</th><th>启用</th><th>操作</th></tr></thead><tbody><tr v-for="row in rows('rules')" :key="row.id"><td>{{ row.id }}<small>{{ row.pointId }}</small></td><td>{{ row.type }}</td><td>{{ row.threshold }} / {{ row.recovery }}</td><td>{{ row.durationSeconds }}</td><td>{{ row.enabled ? '启用' : '停用' }}</td><td><button v-if="isAdmin" class="text-button mint" @click="edit('rules',row)">编辑规则</button></td></tr></tbody></table></div></section>
    <div v-else-if="section === 'scada'" class="ops-grid"><section class="panel ops-panel"><div class="ops-actions"><h3>站点与标签</h3><button v-if="isAdmin" class="button" @click="edit('station')">新增站点</button><button v-if="isAdmin" class="button" @click="edit('tag')">新增标签</button></div><article v-for="station in rows('station')" :key="station.id" class="ops-record"><strong>{{ station.data.name }}</strong><small>{{ station.id }} · {{ zoneName(station.zoneId) }} · {{ station.data.adapter }}</small><button v-if="isAdmin" class="text-button" @click="edit('station',station)">编辑站点</button><div v-for="tag in rows('tag').filter(item => item.data.stationId === station.id)" :key="tag.id" class="ops-actions"><span>{{ tag.id }} · {{ tag.data.name }} / {{ tag.data.unit }}<small>{{ rows('scada').find(item => item.id === tag.id)?.value ?? '未采集' }} · {{ rows('scada').find(item => item.id === tag.id)?.quality ?? '—' }} · {{ timeLabel(rows('scada').find(item => item.id === tag.id)?.sampledAt ?? null, true) }}</small></span><button class="text-button mint" :disabled="busy" @click="scadaHistory(tag.id)">24h 历史</button><button v-if="isAdmin" class="text-button" @click="edit('tag',tag)">编辑</button></div></article></section><form v-if="isAdmin" class="panel ops-panel" @submit.prevent="sendScada"><h3>只读遥测接收</h3><label>标签<select v-model="scadaForm.tagId"><option v-for="tag in rows('tag')" :key="tag.id" :value="tag.id">{{ tag.id }} · {{ tag.data.name }}</option></select></label><label>来源<input v-model="scadaForm.source" required></label><label>事件号<input v-model="scadaForm.eventId" required></label><label>数值（标签原单位）<input v-model.number="scadaForm.value" type="number" step="any" required></label><label>采样时间（含时区）<input v-model="scadaForm.sampledAt" required></label><label>质量<select v-model="scadaForm.quality"><option>GOOD</option><option>BAD</option></select></label><button class="button primary" :disabled="busy">保存遥测</button></form></div>
    <section v-else-if="section === 'gis'" class="panel ops-panel"><div class="ops-actions"><h3>GIS 图层服务</h3><button v-if="isAdmin" class="button" @click="edit('layer')">新增 WMS / 本地图层</button></div><label>WGS84 视野 west,south,east,north<input v-model="bbox"></label><article v-for="row in rows('layer')" :key="row.id" class="ops-record"><strong>{{ row.data.name }}</strong><small>{{ row.data.service }} · {{ row.data.typeName }} · {{ row.data.url || '本地 PostGIS' }}</small><div class="ops-actions"><button class="button" :disabled="busy" @click="mapQuery(row as CatalogEntry)">{{ row.data.service === 'local' ? '查询 GeoJSON' : '预览 WMS' }}</button><button v-if="isAdmin" class="text-button" @click="edit('layer',row)">编辑图层</button></div></article><img v-if="wmsPreview" :src="wmsPreview" class="ops-wms" alt="外部 WMS 图层预览" @error="message='WMS 图片加载失败，请检查 GeoServer 地址和图层配置';failed=true"><form v-if="isAdmin" class="ops-import" @submit.prevent="action(() => operations('/gis/import',token,'POST',JSON.parse(geojsonImport)), '空间资产已导入')"><h3>导入点 / 管线 GeoJSON</h3><p>一次最多 100 个要素；填入已存在的 zoneId。Point 必须包含 name，LineString 还需 diameter（毫米）和 material。编号重复或任一要素错误会整批回滚。</p><textarea v-model="geojsonImport" rows="12" class="ops-json" aria-label="资产导入 GeoJSON"></textarea><button class="button primary" :disabled="busy">校验并导入</button></form></section>
    <section v-else-if="section === 'models'" class="panel ops-panel"><div class="ops-actions"><h3>模型与工况</h3><button v-if="isAdmin" class="button" @click="edit('model')">新增模型</button><label>需水倍率<input v-model.number="scenario.demandScale" type="number" min="0" max="5" step="0.1"></label><label>水源水头 m<input v-model.number="scenario.supplyHead" type="number" min="1" max="300" step="0.1"></label></div><p>按连续方程累积下游流量，采用 Hazen-Williams 沿程损失。仅单水源、无环连通树；不支持的模型会拒绝保存。计算压力始终标为计算结果。</p><div class="ops-models"><article v-for="row in rows('model')" :key="row.id" class="ops-record"><strong>{{ row.data.name }}</strong><small>{{ row.id }} · v{{ row.version }} · {{ row.data.nodes?.length }} 节点 / {{ row.data.links?.length }} 管段</small><div class="ops-actions"><button v-if="canOperate" class="button primary" :disabled="busy" @click="runModel(row as CatalogEntry)">运行工况</button><button v-if="isAdmin" class="text-button" @click="edit('model',row)">编辑模型</button></div></article></div><h3>持久化计算任务</h3><div class="table-scroll"><table><thead><tr><th>任务 / 模型</th><th>状态</th><th>提交时间</th><th>结果</th></tr></thead><tbody><tr v-for="task in rows('tasks')" :key="task.id"><td>{{ task.id }}<small>{{ task.modelId }}</small></td><td>{{ task.status }}<small>{{ task.error }}</small></td><td>{{ timeLabel(task.createdAt,true) }}</td><td><button class="text-button mint" @click="preview=task">查看工况与结果</button></td></tr></tbody></table></div></section>
    <div v-else-if="section === 'reports'"><section class="panel ops-panel"><form class="ops-inline" @submit.prevent="report"><h3>分区小时压力报表</h3><label>开始（北京时间）<input v-model="reportRange.start" type="datetime-local" step="3600" required></label><label>结束（北京时间）<input v-model="reportRange.end" type="datetime-local" step="3600" required></label><button class="button primary" :disabled="busy">查询报表</button><button type="button" class="button" :disabled="!reports.length" @click="exportReport">导出 CSV</button></form><div class="table-scroll"><table><thead><tr><th>分区</th><th>样本数</th><th>最小 MPa</th><th>最大 MPa</th><th>平均 MPa</th><th>低压 / 高压样本</th></tr></thead><tbody><tr v-for="row in reports" :key="row.zoneId"><td>{{ row.name }}</td><td>{{ row.samples }}</td><td>{{ row.minMpa ?? '—' }}</td><td>{{ row.maxMpa ?? '—' }}</td><td>{{ row.avgMpa ?? '—' }}</td><td>{{ row.lowSamples }} / {{ row.highSamples }}</td></tr></tbody></table></div></section><section class="panel ops-panel"><h3>最新告警与处置</h3><p>这里包含实时规则新建的事件；工单进度与信号恢复分别保存。</p><div class="table-scroll"><table><thead><tr><th>事件 / 测点</th><th>分区 / 时间</th><th>信号 / 处置</th><th>说明与操作</th></tr></thead><tbody><tr v-for="row in rows('alarms')" :key="row.id"><td>{{ row.type }} · {{ row.pointId }}<small>{{ row.id }}</small></td><td>{{ zoneName(row.zoneId) }}<small>{{ timeLabel(row.startedAt,true) }}</small></td><td>{{ row.signal }} / {{ row.workflow }}</td><td><template v-if="canOperate && row.workflow !== 'closed'"><input v-model="alarmNotes[row.id]" aria-label="告警处置说明" placeholder="关闭时必填处置说明" maxlength="500"><button v-if="row.workflow === 'pending'" class="text-button mint" :disabled="busy" @click="changeAlarm(row,'acknowledged')">确认</button><button v-if="['acknowledged','processing'].includes(row.workflow)" class="text-button mint" :disabled="busy" @click="changeAlarm(row,'processing')">处理中</button><button v-if="row.signal === 'recovered'" class="text-button mint" :disabled="busy" @click="changeAlarm(row,'closed')">关闭</button></template><span v-else>{{ row.note || '只读' }}</span><button class="text-button" :disabled="busy" @click="action(async () => { preview = await operations('/alarms/'+encodeURIComponent(row.id)+'/actions',token) },'已读取处置审计',false)">时间线</button></td></tr></tbody></table></div></section><div class="ops-grid"><section class="panel ops-panel"><div class="ops-actions"><h3>处置工单</h3><button v-if="canOperate" class="button" @click="edit('workorder')">创建工单</button></div><article v-for="row in rows('workorder')" :key="row.id" class="ops-record"><strong>{{ row.data.name }}</strong><small>{{ row.data.alarmId }} · {{ row.data.owner }} · {{ row.data.status }}</small><p>{{ row.data.note }}</p><button v-if="canOperate" class="text-button mint" @click="edit('workorder',row)">更新进度</button></article><p v-if="!rows('workorder').length">暂无工单，可填写现有告警编号创建。工单完成与告警信号恢复独立记录。</p></section><section class="panel ops-panel"><h3>站内通知</h3><article v-for="row in rows('notifications')" :key="row.id" class="ops-record"><strong>{{ row.message }}</strong><small>{{ row.alarmId }} · {{ timeLabel(row.createdAt,true) }}</small><button v-if="!row.readAt" class="text-button mint" :disabled="busy" @click="action(() => operations('/notifications/'+row.id+'/read',token,'POST'),'已标记阅读')">标记已读</button><span v-else>已读</span></article><p v-if="!rows('notifications').length">规则产生新告警时会在同一事务写入通知。</p></section></div></div>
    <div v-else-if="section === 'system'" class="ops-grid"><section class="panel ops-panel"><h3>账号与分区权限</h3><p v-if="!isAdmin">当前身份为 {{ workspace.actor.role }}，账号管理仅管理员可用。</p><form v-if="isAdmin" @submit.prevent="createUser"><label>账号<input v-model="user.username" required pattern="[A-Za-z0-9_-]{3,50}"></label><label>显示名<input v-model="user.displayName" required maxlength="50"></label><label>初始密码（至少十位）<input v-model="user.password" type="password" autocomplete="new-password" minlength="10" maxlength="128" required></label><label>角色<select v-model="user.role"><option value="viewer">只读 viewer</option><option value="operator">操作员 operator</option><option value="admin">管理员 admin</option></select></label><label>分区（不选为全市）<select v-model="user.zones" multiple><option v-for="zone in workspace.zones" :key="zone.id" :value="zone.id">{{ zone.name }}</option></select></label><button class="button primary" :disabled="busy">创建账号</button></form><article v-for="row in rows('users')" :key="row.username" class="ops-record"><strong>{{ row.displayName }} · {{ row.username }}</strong><small>{{ row.role }} · {{ row.enabled ? '启用' : '停用' }} · {{ row.zoneIds }}</small><button v-if="row.username !== workspace.actor.username" class="text-button" :disabled="busy" @click="action(() => operations('/users/'+encodeURIComponent(row.username),token,'PATCH',{enabled:!row.enabled}),'账号状态已更新')">{{ row.enabled ? '停用' : '启用' }}</button></article></section><section class="panel ops-panel"><h3>管理操作审计</h3><article v-for="row in rows('audit')" :key="row.id" class="ops-record"><strong>{{ row.actor }} · {{ row.action }}</strong><small>{{ row.target }} · {{ timeLabel(row.operatedAt,true) }}</small></article><p v-if="!rows('audit').length">暂无可见审计记录。</p></section></div>
    <section v-if="preview" class="panel ops-panel ops-result"><div class="ops-actions"><h3>接口结果 / 计算证据</h3><button class="button" @click="downloadJson('水务模块结果.json', preview)">下载 JSON</button><button class="text-button" @click="preview=undefined">收起</button></div><GeoJsonPreview v-if="featurePreview" :collection="featurePreview"/><div v-if="resultNodes.length" class="table-scroll"><p>计算结果尚未校核；偏差 = 计算压力 − 业务快照实测压力。缺测不填零。</p><table><thead><tr><th>节点</th><th>计算水头 m</th><th>计算压力 MPa</th><th>实测 MPa</th><th>偏差 MPa</th></tr></thead><tbody><tr v-for="node in resultNodes" :key="node.id"><td>{{ node.id }}</td><td>{{ node.headM.toFixed(3) }}</td><td>{{ node.pressureMpa.toFixed(3) }}</td><td>{{ node.measuredMpa?.toFixed(3) ?? '缺测' }}</td><td>{{ node.deltaMpa?.toFixed(3) ?? '—' }}</td></tr></tbody></table></div><div v-if="resultSamples.length" class="table-scroll"><table><thead><tr><th>采样时间 / 北京时间</th><th>标签原单位数值</th><th>质量</th></tr></thead><tbody><tr v-for="(sample,index) in resultSamples" :key="index"><td>{{ timeLabel(sample.sampledAt,true) }}</td><td>{{ sample.value }}</td><td>{{ sample.quality }}</td></tr></tbody></table></div><details><summary>查看原始接口结果</summary><pre>{{ JSON.stringify(preview,null,2) }}</pre></details></section>
  </template>
  <p v-if="busy" class="ops-feedback" role="status">正在读取或保存服务器数据…</p><p v-if="message" :class="['ops-feedback',{error:failed}]" :role="failed ? 'alert' : 'status'">{{ message }}</p>
  <div v-if="editing" class="modal-backdrop centered" @click.self="editing=undefined"><form class="ops-editor info-modal" role="dialog" aria-modal="true" aria-label="业务配置编辑" @submit.prevent="save"><div class="ops-actions"><h3>{{ editing.version === undefined ? '新增' : '编辑' }} {{ editing.kind }}</h3><button type="button" class="button subtle" @click="editing=undefined">关闭</button></div><label>业务编号<input v-model="editing.id" :disabled="editing.version !== undefined" required maxlength="64"></label><label v-if="!['points','pipes','rules'].includes(editing.kind)">所属分区<select v-model="editing.zoneId"><option v-if="editing.kind==='layer'" value="">公共图层</option><option v-for="zone in workspace?.zones" :key="zone.id" :value="zone.id">{{ zone.name }}</option></select></label><label v-for="[key,label,type] in fields[editing.kind]" :key="key">{{ label }}<select v-if="key==='alarmId'" v-model="form[key]" required @change="editing.zoneId = rows('alarms').find(row => row.id === form[key])?.zoneId"><option disabled value="">选择关联告警</option><option v-for="alarm in rows('alarms')" :key="alarm.id" :value="alarm.id">{{ alarm.pointId }} · {{ alarm.type }} · {{ alarm.id }}</option></select><input v-else-if="type==='checkbox'" v-model="form[key]" type="checkbox"><input v-else-if="type==='number'" v-model.number="form[key]" type="number" step="any" required><input v-else v-model="form[key]" :required="!['url','pointId'].includes(key)" maxlength="500"></label><label v-if="editing.kind==='model'">拓扑 JSON（nodes 与 links）<textarea v-model="topology" class="ops-json" rows="15"></textarea></label><p v-if="message && failed" class="ops-feedback error" role="alert">{{ message }}</p><button class="button primary" :disabled="busy">保存并检查版本</button></form></div>
</section>
</template>
