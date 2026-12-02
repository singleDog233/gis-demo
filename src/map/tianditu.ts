import TileLayer from 'ol/layer/Tile.js'
import WMTS from 'ol/source/WMTS.js'
import WMTSTileGrid from 'ol/tilegrid/WMTS.js'
import type ImageTile from 'ol/ImageTile.js'
import type Tile from 'ol/Tile.js'
import TileState from 'ol/TileState.js'

/** 底图选择：固定离线矢量、在线矢量或在线影像。 */
export type Basemap = 'offline' | 'vector' | 'imagery'
/** 仅校验 Key 格式；授权范围和配额由天地图服务判定。 */
export const isTiandituKey = (value: string) => /^[a-z0-9]{32}$/i.test(value.trim())

/** 重试时轮换天地图 t0–t7 主机，保留瓦片路径和查询参数。 */
export function tiandituRetryUrl(source: string, attempt: number): string {
  const url = new URL(source)
  const host = /^t([0-7])\.tianditu\.gov\.cn$/.exec(url.hostname)
  if (host) url.hostname = 't' + ((Number(host[1]) + attempt) % 8) + '.tianditu.gov.cn'
  return url.toString()
}

/** 带有限次数重试的 WMTS 数据源，销毁时取消所有待执行重试。 */
class RetryingWMTS extends WMTS {
  /** 各瓦片已重试次数，弱引用避免长期保留已释放瓦片。 */
  private attempts = new WeakMap<Tile, number>()
  /** 尚未执行的重试计时器集合。 */
  private retryTimers = new Set<ReturnType<typeof setTimeout>>()

  /** 初始化瓦片加载器，失败后最多追加两次重试，间隔 400/800 毫秒。 */
  constructor(options: ConstructorParameters<typeof WMTS>[0]) {
    super(options)
    this.setTileLoadFunction((tile, source) => {
      const image = (tile as ImageTile).getImage() as HTMLImageElement
      image.src = tiandituRetryUrl(source, this.attempts.get(tile) ?? 0)
    })
    this.on('tileloaderror', event => {
      const attempt = this.attempts.get(event.tile) ?? 0
      if (attempt >= 2) return
      this.attempts.set(event.tile, attempt + 1)
      const timer = setTimeout(() => {
        this.retryTimers.delete(timer)
        if (event.tile.getState() === TileState.ERROR) event.tile.load()
      }, 400 * 2 ** attempt)
      this.retryTimers.add(timer)
    })
  }

  /** 清理重试任务，防止图层切换后继续加载旧瓦片。 */
  protected override disposeInternal() {
    this.retryTimers.forEach(timer => clearTimeout(timer))
    this.retryTimers.clear()
    super.disposeInternal()
  }
}

/** 创建 EPSG:3857 基础瓦片和中文注记；只有显式选择在线模式时调用。 */
export function createTiandituLayers(mode: Exclude<Basemap, 'offline'>, key: string): TileLayer<WMTS>[] {
  if (!isTiandituKey(key)) throw new Error('请输入天地图控制台分配的 32 位 Key')
  const layers = mode === 'vector' ? ['vec', 'cva'] : ['img', 'cia']
  const halfWorld = 20037508.342789244
  return layers.map(layer => new TileLayer({
    source: new RetryingWMTS({
      urls: Array.from({ length: 8 }, (_, index) => `https://t${index}.tianditu.gov.cn/${layer}_w/wmts?tk=${encodeURIComponent(key.trim())}`),
      layer,
      matrixSet: 'w',
      format: 'tiles',
      style: 'default',
      projection: 'EPSG:3857',
      tileGrid: new WMTSTileGrid({
        origin: [-halfWorld, halfWorld],
        resolutions: Array.from({ length: 18 }, (_, index) => halfWorld * 2 / 256 / 2 ** (index + 1)),
        matrixIds: Array.from({ length: 18 }, (_, index) => String(index + 1)),
      }),
      crossOrigin: 'anonymous',
      wrapX: false,
      attributions: '<a href="https://www.tianditu.gov.cn/" target="_blank" rel="noopener noreferrer">天地图 © 自然资源部</a>',
    }),
  }))
}
