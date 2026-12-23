import L from 'leaflet'
import { MAP_PANES } from '../config/map.config'
import vietnamBoundaryGeoJson from '../data/vietnam-boundary.json'
import vietnamBufferGeoJson from '../data/vietnam-maritime-buffer.json'
import neighboringLandMaskGeoJson from '../data/neighboring-land-mask.json'

export function mountVietnamMaskLayer(map: L.Map, enableMask: boolean): L.LayerGroup {
  const group = L.layerGroup().addTo(map)

  if (typeof L.geoJSON !== 'function') {
    return group
  }

  // 1. Opaque Neighboring Land Mask (fillOpacity: 1.0) che 100% đất liền các nước khác trong display envelope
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
            opacity: 1.0,
            fillColor: '#e2e8f0',
            fillOpacity: 1.0
          },
          interactive: false
        }).addTo(group)
      }
    } catch (err) {
      console.warn('[MAP-002] Failed to render neighboring-land-mask GeoJSON:', err)
    }
  }

  // 2. Geographic Maritime Buffer 50 km (tính trên phép chiếu AEQD, độc lập với Mask)
  try {
    const bufFeatures = (vietnamBufferGeoJson as any)?.features
    if (Array.isArray(bufFeatures) && bufFeatures.length > 0) {
      L.geoJSON(vietnamBufferGeoJson as any, {
        pane: MAP_PANES.BOUNDARY,
        style: {
          stroke: true,
          color: '#38bdf8',
          weight: 1,
          opacity: 0.35,
          dashArray: '4, 6',
          fill: false
        },
        interactive: false
      }).addTo(group)
    }
  } catch (err) {
    console.warn('[MAP-002] Failed to render vietnam-maritime-buffer GeoJSON:', err)
  }

  // 3. Đường biên giới quốc gia Việt Nam (1:10m, nằm trên lớp mask, dưới nhãn đảo và tuyến xe)
  try {
    const vnFeatures = (vietnamBoundaryGeoJson as any)?.features
    if (Array.isArray(vnFeatures) && vnFeatures.length > 0) {
      L.geoJSON(vietnamBoundaryGeoJson as any, {
        pane: MAP_PANES.BOUNDARY,
        style: {
          stroke: true,
          color: '#f97316',
          weight: 1.6,
          opacity: 0.75,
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
