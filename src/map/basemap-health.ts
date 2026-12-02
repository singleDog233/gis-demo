/** 在线底图状态：加载中、完整可用、部分可用或超时不可用。 */
export type BasemapHealth = 'loading' | 'ready' | 'partial' | 'offline'

/** 分别跟踪基础瓦片（索引 0）和注记（索引 1），允许迟到成功恢复可用状态。 */
export function createBasemapHealth() {
  /** 至少成功加载过一张瓦片的图层索引。 */
  const loaded = new Set<number>()
  /** 当前仍有失败记录的图层索引，成功事件会清除对应项。 */
  const failed = new Set<number>()
  /** 是否已超过等待期限；无基础瓦片时才判定不可用。 */
  let expired = false
  return {
    /** 记录图层成功并清除该层失败标记。 */
    loaded(index: number) { loaded.add(index); failed.delete(index) },
    /** 记录图层失败，基础瓦片可用时不隐藏整个地图。 */
    failed(index: number) { failed.add(index) },
    /** 标记等待超时。 */
    expire() { expired = true },
    /** 基础瓦片可用即可展示，只有注记也成功且无失败时才算完整可用。 */
    status(): BasemapHealth {
      if (loaded.has(0)) return loaded.has(1) && failed.size === 0 ? 'ready' : 'partial'
      return expired ? 'offline' : 'loading'
    },
  }
}

/** 带版本的会话配置键，避免旧配置覆盖新发布默认值。 */
export const tiandituSessionKey = 'water-tianditu-config-v2'

/** 仅恢复与当前默认 Key 匹配的会话配置，并兼容无默认值时的旧存储。 */
export function configuredTiandituKey(defaultKey: string, storage: Pick<Storage, 'getItem'>): string {
  try {
    const saved = JSON.parse(storage.getItem(tiandituSessionKey) || 'null')
    if (saved && saved.defaultKey === defaultKey && typeof saved.key === 'string' && /^[a-z0-9]{32}$/i.test(saved.key)) return saved.key
    if (defaultKey) return defaultKey
    const legacy = storage.getItem('water-tianditu-key')?.trim() || ''
    return /^[a-z0-9]{32}$/i.test(legacy) ? legacy : ''
  } catch { return defaultKey }
}
