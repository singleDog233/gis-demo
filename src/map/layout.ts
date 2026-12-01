export function layoutToLonLat(x: number, y: number): [number, number] {
  return [114.30 + (x - 500) * 0.00009, 30.59 + (350 - y) * 0.000075]
}
