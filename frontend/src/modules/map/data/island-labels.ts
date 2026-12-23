export interface IslandPoint {
  name: string
  latitude: number
  longitude: number
}

export interface IslandLabelConfig {
  id: string
  name: string
  adminUnit: string
  coordinates: {
    latitude: number
    longitude: number
  }
  minZoom: number
  maxZoom: number
  keyIslands: IslandPoint[]
}

export const VIETNAM_ISLAND_LABELS: IslandLabelConfig[] = [
  {
    id: 'hoang-sa',
    name: 'QUẦN ĐẢO HOÀNG SA',
    adminUnit: 'Huyện đảo Hoàng Sa · TP. Đà Nẵng · Việt Nam',
    coordinates: {
      latitude: 15.25,
      longitude: 112.1
    },
    minZoom: 5,
    maxZoom: 18,
    keyIslands: [
      { name: 'Đảo Hoàng Sa', latitude: 16.5333, longitude: 111.6167 },
      { name: 'Đảo Phú Lâm', latitude: 16.8333, longitude: 112.3333 },
      { name: 'Đảo Tri Tôn', latitude: 15.7833, longitude: 111.2000 }
    ]
  },
  {
    id: 'truong-sa',
    name: 'QUẦN ĐẢO TRƯỜNG SA',
    adminUnit: 'Huyện đảo Trường Sa · Tỉnh Khánh Hòa · Việt Nam',
    coordinates: {
      latitude: 9.15,
      longitude: 113.0
    },
    minZoom: 5,
    maxZoom: 18,
    keyIslands: [
      { name: 'Đảo Trường Sa Lớn', latitude: 8.6442, longitude: 111.9197 },
      { name: 'Đảo Song Tử Tây', latitude: 11.4289, longitude: 114.3317 },
      { name: 'Đảo Sinh Tồn', latitude: 9.8833, longitude: 114.3167 },
      { name: 'Đảo Nam Yết', latitude: 10.1800, longitude: 114.3650 }
    ]
  }
]
