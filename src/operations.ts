import { request } from './api'

/** 工作台认证身份，空分区列表代表全市。 */
export interface Operator {
  /** 已认证账号。 */
  username: string
  /** admin 管理员、operator 操作员、viewer 只读。 */
  role: string
  /** 授权分区编号。 */
  zones: string[]
}
/** 持久化台账文档，字段按 kind 由服务端检查。 */
export interface CatalogEntry {
  /** 业务编号。 */
  id: string
  /** 分区编号，公共图层可为空。 */
  zoneId?: string
  /** 类型化业务内容，编辑器保留未改动的扩展字段。 */
  data: Record<string, unknown>
  /** 乐观锁版本号。 */
  version: number
}
/** 模块首屏结果；各列表由服务端按身份分区过滤。 */
export interface Workspace {
  /** 认证身份。 */
  actor: Operator
  /** 大屏业务时刻。 */
  asOf: string
  /** 分区及名称。 */
  zones: Array<{ id: string; name: string }>
  /** 资产、接入、规则等类型列表，页面按当前模块选择。 */
  [key: string]: unknown
}
/** 使用内存凭证调用工作台接口，超过三十秒终止；不存 localStorage。 */
export function operations<T>(path: string, token: string, method = 'GET', body?: unknown): Promise<T> {
  return request<T>('/ops' + path, {
    method,
    signal: AbortSignal.timeout(30000),
    headers: { Authorization: 'Bearer ' + token, ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  })
}
/** 在浏览器内下载 API 返回的 GeoJSON 或模型结果。 */
export function downloadJson(filename: string, value: unknown): void {
  const url = URL.createObjectURL(new Blob([JSON.stringify(value, null, 2)], { type: 'application/json' }))
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
