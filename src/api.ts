import type { Alarm, Point, Zone, Pipe, Workflow } from './domain'

/** 首屏一次性加载的数据，同一响应中的业务数据来自一致快照。 */
export interface Bootstrap {
  /** 服务端查询上下文。 */
  meta: {
    /** 运行模式，demo 使用固定演示时刻，live 使用当前时间。 */
    mode: string
    /** 业务查询截止时刻，带时区。 */
    asOf: string
    /** 业务数据来源。 */
    source: string
    /** 是否已配置服务端写凭证，不代表当前用户已授权。 */
    writable: boolean
  }
  /** 供水分区与边界。 */
  zones: Zone[]
  /** 测点最新压力及状态。 */
  points: Point[]
  /** 管段属性与几何。 */
  pipes: Pipe[]
  /** 告警事件及当前处置版本。 */
  alarms: Alarm[]
  /** 服务端分区汇总；页面当前按筛选后的测点计算展示指标。 */
  dashboard: unknown[]
}

/** 指定测点的压力历史，不使用前端生成值填补缺测。 */
export interface PressureHistory {
  /** 测点业务编号。 */
  pointId: string
  /** 查询截止时刻，带时区。 */
  asOf: string
  /** 历史跨度，单位小时，服务端允许 1–168。 */
  hours: number
  /** 五分钟时间格：[Unix 毫秒时间戳, 压力 MPa]；null 表示缺测或无效。 */
  samples: Array<[number, number | null]>
}

/** 保留 HTTP 状态码，供页面识别鉴权失败或版本冲突。 */
export class ApiError extends Error {
  /** HTTP 响应状态码。 */
  public status: number

  /** 保存服务端返回的错误消息及状态码。 */
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

/** 同源 API 请求；禁用缓存，未传入取消信号时默认 15 秒超时。 */
export async function request<T>(path:string,init:RequestInit={}):Promise<T> {
 const response = await fetch('/api'+path,{...init,signal:init.signal??AbortSignal.timeout(15000),cache:'no-store',headers:{Accept:'application/json',...init.headers}})
 const body = await response.json().catch(()=>null)
 if (!response.ok) throw new ApiError(response.status,body?.message??'数据服务暂不可用，请重试')
 if (body === null) throw new ApiError(502,'服务返回格式不正确')
 return body as T
}
/** 获取首屏数据；连接失败交由页面提示重试。 */
export const fetchBootstrap = () => request<Bootstrap>('/bootstrap')
/** 查询指定小时数的压力历史，支持取消已过期的请求。 */
export const fetchHistory = (id:string,hours:number,signal?:AbortSignal) => request<PressureHistory>('/points/'+encodeURIComponent(id)+'/history?hours='+hours,{signal})
/** 携带当前版本与操作凭证保存处置状态；并发版本冲突由服务端返回 409。 */
export const saveAlarm = (alarm:Alarm,workflow:Workflow,owner:string,note:string,token:string) => request<Pick<Alarm,'id'|'workflow'|'owner'|'note'|'version'>>('/ops/alarms/'+encodeURIComponent(alarm.id)+'/workflow',{method:'PATCH',headers:{'Content-Type':'application/json',Authorization:'Bearer '+token},body:JSON.stringify({workflow,owner,note,version:alarm.version})})
