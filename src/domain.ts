import fixture from './data/fixture.json'
import { layoutToLonLat } from './map/layout'

export type PointStatus = 'normal' | 'low' | 'high' | 'offline'
export type Workflow = 'pending' | 'acknowledged' | 'processing' | 'closed'
export interface Point { id: string; deviceId: string; name: string; zoneId: string; x: number; y: number; pressure: number | null; status: PointStatus; battery: number; sampledAt: string; lowLimit: number; highLimit: number; pipeDiameter: number }
export interface Alarm { id: string; pointId: string; type: string; level: string; title: string; value: number | null; threshold: number | null; startedAt: string; signal: string; workflow: Workflow; owner: string; note: string }
export const zones = fixture.zones
export const baseTime = fixture.asOf
export const statusLabels: Record<PointStatus, string> = { normal: '压力正常', low: '低压异常', high: '高压异常', offline: '数据缺失' }
export const statusColors: Record<PointStatus, string> = { normal: '#49d7b7', low: '#ef9a60', high: '#ff6978', offline: '#8194a4' }
export const workflowLabels: Record<Workflow, string> = { pending: '待确认', acknowledged: '已确认', processing: '处理中', closed: '已关闭' }
export function initialPoints(): Point[] { return structuredClone(fixture.points) as Point[] }
export function initialAlarms(): Alarm[] { return structuredClone(fixture.alarms) as Alarm[] }
export function zoneName(id: string): string { return zones.find(zone => zone.id === id)?.name ?? id }
export function timeLabel(value: string | number, date = false): string { return new Intl.DateTimeFormat('zh-CN', { timeZone: 'Asia/Shanghai', ...(date ? { month: '2-digit', day: '2-digit' } as const : {}), hour: '2-digit', minute: '2-digit', hour12: false }).format(new Date(value)) }
export function elapsed(value: string): string { const minutes = Math.max(0, Math.floor((Date.parse(baseTime) - Date.parse(value)) / 60000)); return minutes >= 60 ? Math.floor(minutes / 60) + '小时' + minutes % 60 + '分' : minutes + '分钟' }
export const position = layoutToLonLat
export function history(point: Point, hours = 24): Array<[number, number | null]> {
  const end = Date.parse(baseTime)
  const seed = Number(point.id.slice(1))
  const length = hours * 12
  return Array.from({length: length + 1}, (_, index) => {
    const age = (length - index) * 5
    if (point.status === 'offline' && age < 90) return [end - age * 60000, null]
    let value = 0.32 + Math.sin((2016 - age / 5) / 14 + seed) * 0.023 + Math.cos((2016 - age / 5) / 5 + seed) * 0.009 + (seed % 6) * 0.006
    if (point.status === 'low' && age < 35) value = (point.pressure ?? 0.15) + Math.sin(2016 - age / 5) * 0.004
    if (point.status === 'high' && age < 20) value = (point.pressure ?? 0.62) + Math.sin(2016 - age / 5) * 0.004
    if (age === 0 && point.pressure !== null) value = point.pressure
    return [end - age * 60000, Number(value.toFixed(3))]
  })
}
export function csvCell(value: unknown): string { let text = String(value ?? ''); if (/^[=+@-]/.test(text)) text = "'" + text; return '"' + text.replaceAll('"', '""') + '"' }
export function downloadCsv(filename: string, rows: unknown[][]): void { const blob = new Blob(['\uFEFF' + rows.map(row => row.map(csvCell).join(',')).join('\r\n')], {type:'text/csv;charset=utf-8;'}); const url = URL.createObjectURL(blob); const link = document.createElement('a'); link.href = url; link.download = filename; link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000) }

