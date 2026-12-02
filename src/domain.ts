import { reactive } from 'vue'

/** 测点数据状态；缺测与无效数据分别展示，避免误判为压力正常。 */
export type PointStatus = 'normal' | 'low' | 'high' | 'offline' | 'invalid'
/** 人工处置状态，与设备信号是否恢复分别维护。 */
export type Workflow = 'pending' | 'acknowledged' | 'processing' | 'closed'

/** 压力监测点及数据库查询时刻的最新状态。 */
export interface Point {
  /** 测点业务编号，也是地图要素和历史查询的关联键。 */
  id: string
  /** 当前绑定的 IoT 设备编号；未绑定时由页面显示占位文本。 */
  deviceId: string
  /** 测点展示名称。 */
  name: string
  /** 所属供水分区编号。 */
  zoneId: string
  /** WGS84 经度，单位为度。 */
  longitude: number
  /** WGS84 纬度，单位为度。 */
  latitude: number
  /** 最新压力，单位 MPa；缺测或无有效值时为 null。 */
  pressure: number | null
  /** 服务端按阈值、数据质量及新鲜度计算的状态。 */
  status: PointStatus
  /** 设备电量百分比；尚未采集时为 null。 */
  battery: number | null
  /** 最近采样时间，带时区的时间字符串；无记录时为 null。 */
  sampledAt: string | null
  /** 低压告警阈值，单位 MPa。 */
  lowLimit: number
  /** 高压告警阈值，单位 MPa。 */
  highLimit: number
  /** 关联管段的最大口径，单位毫米；无关联时为 null。 */
  pipeDiameter: number | null
}

/** 告警事件；人工处置字段通过带版本号的接口保存。 */
export interface Alarm {
  /** 告警业务编号。 */
  id: string
  /** 触发告警的测点编号。 */
  pointId: string
  /** 告警类型，例如 low、high、offline。 */
  type: string
  /** 原始严重级别，例如 critical、warning。 */
  level: string
  /** 告警标题。 */
  title: string
  /** 触发压力，单位 MPa；缺测告警可为 null。 */
  value: number | null
  /** 触发规则中的压力阈值，单位 MPa；非压力告警可为 null。 */
  threshold: number | null
  /** 事件开始时间，带时区。 */
  startedAt: string
  /** 设备信号状态；人工处置接口无权修改。 */
  signal: string
  /** 人工确认、处理或关闭进度。 */
  workflow: Workflow
  /** 处置负责人，与凭证对应的审计操作者分别记录。 */
  owner: string
  /** 人工处置说明。 */
  note: string
  /** 乐观锁版本号，保存时必须携带当前值。 */
  version: number
}

/** 数据库返回的 WGS84 GeoJSON 几何。 */
export interface Geometry {
  /** GeoJSON 几何类型，例如 Polygon、LineString。 */
  type: string
  /** 坐标嵌套层级由几何类型决定，交给 GeoJSON 解析器处理。 */
  coordinates: unknown
}

/** 供水分区及其演示边界。 */
export interface Zone {
  /** 分区业务编号。 */
  id: string
  /** 分区完整名称。 */
  name: string
  /** 页面展示的简称。 */
  short: string
  /** 分区展示颜色，十六进制色值。 */
  color: string
  /** WGS84 边界；未维护边界时为 null。 */
  geometry: Geometry | null
}

/** 演示供水管段。 */
export interface Pipe {
  /** 管段业务编号。 */
  id: string
  /** 所属供水分区编号。 */
  zoneId: string
  /** 管段口径，单位毫米。 */
  diameter: number
  /** 管材名称。 */
  material: string
  /** WGS84 管线几何。 */
  geometry: Geometry
}
/** 后端返回的全部分区，原地更新以保留响应式引用。 */
export const zones = reactive<Zone[]>([])
/** 后端返回的全部管段，供地图构建管网图层。 */
export const pipes = reactive<Pipe[]>([])
/** 全量测点，供地图构建完整管网背景。 */
export const networkPoints = reactive<Point[]>([])
/** 当前数据快照上下文，刷新成功后统一更新。 */
export const dataContext = reactive({
  /** 业务查询截止时间；演示模式固定，实时模式取服务端时间。 */
  asOf: '',
  /** 服务端运行模式：demo 或 live。 */
  mode: 'demo',
  /** 业务数据来源标识。 */
  source: 'postgresql',
  /** 服务端是否配置了写操作凭证；实际写入仍需鉴权。 */
  writable: false,
  /** 本地刷新序号，用于触发相同测点的历史曲线重新加载。 */
  revision: 0,
})
/** 测点状态对应的中文文案。 */
export const statusLabels: Record<PointStatus, string> = { normal: '压力正常', low: '低压异常', high: '高压异常', offline: '数据缺失', invalid: '数据无效' }
/** 测点状态对应的地图和曲线颜色。 */
export const statusColors: Record<PointStatus, string> = { normal: '#49d7b7', low: '#ef9a60', high: '#ff6978', offline: '#8194a4', invalid:'#c6a2df' }
/** 人工处置状态对应的中文文案。 */
export const workflowLabels: Record<Workflow, string> = { pending: '待确认', acknowledged: '已确认', processing: '处理中', closed: '已关闭' }
/** 将分区编号解析为名称；未知编号保留原值便于排查。 */
export function zoneName(id: string): string { return zones.find(zone => zone.id === id)?.name ?? id }
/** 按北京时间格式化采样时间；空值和非法时间显示占位符。 */
export function timeLabel(value: string | number | null, date = false): string { if (value === null || !Number.isFinite(new Date(value).getTime())) return '--'; return new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', ...(date ? { month: '2-digit', day: '2-digit' } as const : {}), hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(value)) }
/** 相对业务快照计算事件持续时长，演示模式不随浏览器时间漂移。 */
export function elapsed(value: string): string { const minutes = Math.max(0, Math.floor((Date.parse(dataContext.asOf) - Date.parse(value)) / 60000)); return minutes >= 60 ? Math.floor(minutes / 60) + '小时' + minutes % 60 + '分' : minutes + '分钟' }
/** 转义 CSV 引号，并对可能被表格软件执行的公式前缀加保护。 */
export function csvCell(value: unknown): string { let text = String(value ?? ''); if (/^[=+@-]/.test(text)) text = "'" + text; return '"' + text.replaceAll('"', '""') + '"' }
/** 导出带 UTF-8 BOM 的 CSV，下载触发后释放临时对象地址。 */
export function downloadCsv(filename: string, rows: unknown[][]): void { const blob = new Blob(['\uFEFF' + rows.map(row => row.map(csvCell).join(',')).join('\r\n')], {type:'text/csv;charset=utf-8;'}); const url = URL.createObjectURL(blob); const link = document.createElement('a'); link.href = url; link.download = filename; link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000) }
