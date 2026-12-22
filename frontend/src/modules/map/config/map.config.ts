export const MAP_PANES = {
  MASK: 'velobusMaskPane',
  BOUNDARY: 'velobusBoundaryPane',
  ISLAND_LABEL: 'velobusIslandLabelPane',
  ROUTE: 'velobusRoutePane'
} as const

export const MAP_CONFIG = {
  defaultCenter: [15.8, 108.5] as [number, number],
  defaultZoom: 5,
  minZoom: 5,
  maxZoom: 18,
  maxBoundsViscosity: 1.0,
  // Bao trọn đất liền Việt Nam + Biển Đông (Hoàng Sa & Trường Sa) + khoảng đệm ven biển
  vietnamBounds: [
    [6.5, 101.8],
    [23.8, 117.5]
  ] as [[number, number], [number, number]],
  // Esri World Light Gray Base (No-Labels): không chứa nhãn chữ nước ngoài tại Hoàng Sa / Trường Sa
  primaryTileUrl: 'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}',
  primaryTileMaxNativeZoom: 16,
  primaryAttribution: 'Tiles &copy; Esri &mdash; Esri, DeLorme, NAVTEQ | Bản đồ Việt Nam',
  fallbackTileUrl: 'https://{s}.tile.openstreetmap.fr/osmfr/{z}/{x}/{y}.png',
  fallbackSubdomains: 'abc',
  fallbackAttribution: '&copy; OpenStreetMap France | Bản đồ Việt Nam'
} as const
