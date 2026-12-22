import L from 'leaflet'
import { MAP_PANES } from '../config/map.config'
import vietnamBoundaryGeoJson from '../data/vietnam-boundary.json'
import neighboringLandMaskGeoJson from '../data/neighboring-land-mask.json'

export function mountVietnamMaskLayer(map: L.Map, enableMask: boolean): L.LayerGroup {
  const group = L.layerGroup().addTo(map)

  if (typeof L.geoJSON !== 'function') {
    return group
  }

  // 1. Che phần đất liền các nước lân cận (giữ nguyên vùng biển Đông, đất liền VN, Hoàng Sa & Trường Sa)
  if (enableMask) {
    try {
      const features = (neighboringLandMaskGeoJson as any)?.features
      if (Array.isArray(features) && features.length > 0) {
        L.geoJSON(neighboringLandMaskGeoJson as any, {
          pane: MAP_PANES.MASK,
          style: {
            stroke: true,
            color: '#cbd5e1',
            weight: 0.8,
            opacity: 0.7,
            fillColor: '#e2e8f0',
            fillOpacity: 0.86
          },
          interactive: false
        }).addTo(group)
      }
    } catch (err) {
      console.warn('[MAP-002] Failed to render neighboring-land-mask GeoJSON:', err)
    }
  }

  // 2. Đường biên giới quốc gia Việt Nam (nằm trên lớp mask, dưới nhãn đảo và tuyến xe)
  try {
    const vnFeatures = (vietnamBoundaryGeoJson as any)?.features
    if (Array.isArray(vnFeatures) && vnFeatures.length > 0) {
      L.geoJSON(vietnamBoundaryGeoJson as any, {
        pane: MAP_PANES.BOUNDARY,
        style: {
          stroke: true,
          color: '#f97316',
          weight: 1.5,
          opacity: 0.65,
          fill: false
        },
        interactive: false
      }).addTo(group)
    }
  } catch (err) {
    console.warn('[MAP-002] Failed to render vietnam-boundary GeoJSON:', err)
  }

  return group
}
