/** 将旧样例画布 x/y 映射到宁波附近的虚构经纬度；运行时业务地图使用数据库几何。 */
export function layoutToLonLat(x: number, y: number): [number, number] {
  return [121.55 + (x - 500) * 0.0006, 29.86 + (350 - y) * 0.00045]
}
