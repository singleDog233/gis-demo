import proj4 from 'proj4'
import { register } from 'ol/proj/proj4.js'
import { transform } from 'ol/proj.js'
import { layoutToLonLat } from './layout.ts'

export const localProjection = {
  code: 'LOCAL:CHENGCHUAN_DEMO',
  srid: 990001,
  name: '澄川演示地方平面坐标系',
  proj4: '+proj=tmerc +lat_0=30.59 +lon_0=114.3 +k=1 +x_0=50000 +y_0=50000 +datum=WGS84 +units=m +no_defs',
  wkt: 'PROJCS["Chengchuan_Demo_Local_Grid",GEOGCS["GCS_WGS_1984",DATUM["D_WGS_1984",SPHEROID["WGS_1984",6378137,298.257223563]],PRIMEM["Greenwich",0],UNIT["Degree",0.0174532925199433]],PROJECTION["Transverse_Mercator"],PARAMETER["latitude_of_origin",30.59],PARAMETER["central_meridian",114.3],PARAMETER["scale_factor",1],PARAMETER["false_easting",50000],PARAMETER["false_northing",50000],UNIT["Meter",1]]',
} as const

proj4.defs(localProjection.code, localProjection.wkt)
register(proj4)

export { layoutToLonLat }

export function layoutToLocal(x: number, y: number): [number, number] {
  return proj4('EPSG:4326', localProjection.code, layoutToLonLat(x, y)) as [number, number]
}

export function localToLonLat(coordinate: number[]): [number, number] {
  return proj4(localProjection.code, 'EPSG:4326', coordinate) as [number, number]
}

export function localToMap(coordinate: number[]): number[] {
  return transform(coordinate, localProjection.code, 'EPSG:3857')
}

export function mapToLocal(coordinate: number[]): number[] {
  return transform(coordinate, 'EPSG:3857', localProjection.code)
}
