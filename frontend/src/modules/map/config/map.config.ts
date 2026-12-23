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
  // Viewport bounds bao trọn đất liền Việt Nam + Biển Đông (Hoàng Sa & Trường Sa)
  vietnamBounds: [
    [6.5, 101.8],
    [23.8, 117.5]
  ] as [[number, number], [number, number]],
  // Esri World Light Gray Base (No-Labels): basemap duy nhất, không dùng fallback có nhãn
  primaryTileUrl: 'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/{z}/{y}/{x}',
  primaryTileMaxNativeZoom: 16,
  primaryAttribution: 'Tiles &copy; Esri &mdash; Esri, DeLorme, NAVTEQ | Bản đồ Việt Nam'
} as const
