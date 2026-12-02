import proj4 from 'proj4'
import { register } from 'ol/proj/proj4.js'
import { transform } from 'ol/proj.js'
import { layoutToLonLat } from './layout.ts'

/** 虚构宁波地方平面投影，仅用于演示转换，不能作为真实工程坐标依据。 */
export const localProjection = {
  /** OpenLayers 与 Proj4 使用的本地投影标识。 */
  code: 'LOCAL:NINGBO_DEMO',
  /** 演示数据库自定义 SRID，非 EPSG 官方编号。 */
  srid: 990002,
  /** 页面展示名称。 */
  name: '宁波演示地方平面坐标系',
  /** 横轴墨卡托参数；中央经线 121.55°，原点纬度 29.86°，假东/北各 50000 米。 */
  proj4: '+proj=tmerc +lat_0=29.86 +lon_0=121.55 +k=1 +x_0=50000 +y_0=50000 +datum=WGS84 +units=m +no_defs',
  /** 与下载 .prj 对应的 WKT 定义，坐标单位为米。 */
  wkt: 'PROJCS["Ningbo_Demo_Local_Grid",GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137,298.257223563]],PRIMEM["Greenwich",0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["latitude_of_origin",29.86],PARAMETER["central_meridian",121.55],PARAMETER["scale_factor",1],PARAMETER["false_easting",50000],PARAMETER["false_northing",50000],UNIT["Meter",1]]',
} as const

proj4.defs(localProjection.code, localProjection.wkt)
register(proj4)

export { layoutToLonLat }

/** 将旧演示画布位置转为地方平面坐标，仅供样例数据转换与校验。 */
export function layoutToLocal(x: number, y: number): [number, number] {
  return proj4('EPSG:4326', localProjection.code, layoutToLonLat(x, y)) as [number, number]
}

/** 将地方平面 E/N（米）转为 WGS84 经度/纬度（度）。 */
export function localToLonLat(coordinate: number[]): [number, number] {
  return proj4(localProjection.code, 'EPSG:4326', coordinate) as [number, number]
}

/** 将地方平面 E/N（米）转为地图 EPSG:3857 坐标。 */
export function localToMap(coordinate: number[]): number[] {
  return transform(coordinate, localProjection.code, 'EPSG:3857')
}

/** 将地图 EPSG:3857 坐标转为地方平面 E/N（米）。 */
export function mapToLocal(coordinate: number[]): number[] {
  return transform(coordinate, 'EPSG:3857', localProjection.code)
}
