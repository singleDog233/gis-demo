import TileLayer from 'ol/layer/Tile.js'
import WMTS from 'ol/source/WMTS.js'
import WMTSTileGrid from 'ol/tilegrid/WMTS.js'

export type Basemap = 'offline' | 'vector' | 'imagery'
export const isTiandituKey = (value: string) => /^[a-z0-9]{32}$/i.test(value.trim())

export function createTiandituLayers(mode: Exclude<Basemap, 'offline'>, key: string): TileLayer<WMTS>[] {
  if (!isTiandituKey(key)) throw new Error('请输入天地图控制台分配的 32 位 Key')
  const layers = mode === 'vector' ? ['vec', 'cva'] : ['img', 'cia']
  const halfWorld = 20037508.342789244
  return layers.map(layer => new TileLayer({
    source: new WMTS({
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
