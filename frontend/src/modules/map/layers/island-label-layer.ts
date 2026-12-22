import L from 'leaflet'
import { MAP_PANES } from '../config/map.config'
import { VIETNAM_ISLAND_LABELS, type IslandLabelConfig } from '../data/island-labels'

export interface IslandLayerHandle {
  layerGroup: L.LayerGroup
  cleanup: () => void
}

const VIETNAMESE_CITY_LABELS: Array<{ coords: [number, number]; name: string; minZoom: number }> = [
  { coords: [21.0285, 105.8542], name: 'Hà Nội', minZoom: 5 },
  { coords: [20.8449, 106.6881], name: 'Hải Phòng', minZoom: 6 },
  { coords: [16.0544, 108.2022], name: 'Đà Nẵng', minZoom: 5 },
  { coords: [12.2388, 109.1967], name: 'Nha Trang', minZoom: 6 },
  { coords: [11.9404, 108.4583], name: 'Đà Lạt', minZoom: 6 },
  { coords: [10.8231, 106.6297], name: 'TP. Hồ Chí Minh', minZoom: 5 },
  { coords: [10.0452, 105.7469], name: 'Cần Thơ', minZoom: 6 }
]

function buildPureIslandLabelHtml(cfg: IslandLabelConfig): string {
  return `
    <div style="
      white-space:nowrap;
      text-align:center;
      color:#9a3412;
      font-size:11px;
      font-weight:800;
      letter-spacing:0.04em;
      text-shadow:0 1px 3px rgba(255,255,255,0.95),0 -1px 3px rgba(255,255,255,0.95),1px 0 3px rgba(255,255,255,0.95),-1px 0 3px rgba(255,255,255,0.95);
      display:inline-flex;
      align-items:center;
      gap:4px;
    ">
      <span style="color:#dc2626;font-size:10px;">★</span>
      <span>${cfg.name}</span>
    </div>
  `
}

export function mountIslandLabelsLayer(
  map: L.Map,
  configs: IslandLabelConfig[] = VIETNAM_ISLAND_LABELS
): IslandLayerHandle {
  const layerGroup = L.layerGroup().addTo(map)
  const renderedIds = new Set<string>()

  const syncByZoom = () => {
    const currentZoom = typeof map.getZoom === 'function' ? map.getZoom() : 6
    layerGroup.clearLayers()
    renderedIds.clear()

    // 1. Nhãn độc lập QUẦN ĐẢO HOÀNG SA & QUẦN ĐẢO TRƯỜNG SA + các đảo chính
    for (const cfg of configs) {
      if (renderedIds.has(cfg.id)) continue
      if (currentZoom < cfg.minZoom || currentZoom > cfg.maxZoom) continue
      renderedIds.add(cfg.id)

      for (const pt of cfg.keyIslands) {
        if (typeof L.circleMarker === 'function') {
          L.circleMarker([pt.latitude, pt.longitude], {
            pane: MAP_PANES.ISLAND_LABEL,
            radius: currentZoom >= 7 ? 3.5 : 2.5,
            color: '#9a3412',
            weight: 1,
            fillColor: '#ef4444',
            fillOpacity: 0.9
          })
            .bindPopup(`<div style="font-weight:700;font-size:12px;">${pt.name}</div><div style="font-size:11px;opacity:0.8;">${cfg.adminUnit}</div>`)
            .addTo(layerGroup)
        }
      }

      const icon = L.divIcon({
        className: 'velobus-map-text-label',
        html: buildPureIslandLabelHtml(cfg),
        iconSize: [190, 20],
        iconAnchor: [95, 10]
      })

      L.marker([cfg.coordinates.latitude, cfg.coordinates.longitude], {
        pane: MAP_PANES.ISLAND_LABEL,
        icon,
        interactive: true
      })
        .bindPopup(`<div style="font-weight:700;font-size:12px;">${cfg.name}</div><div style="font-size:11px;opacity:0.85;">${cfg.adminUnit}</div>`)
        .addTo(layerGroup)
    }

    // 2. Nhãn BIỂN ĐÔNG
    if (currentZoom >= 5 && currentZoom <= 9) {
      const seaIcon = L.divIcon({
        className: 'velobus-map-text-label',
        html: `<div style="white-space:nowrap;text-align:center;color:#0369a1;font-size:11px;font-weight:700;letter-spacing:0.22em;opacity:0.8;text-shadow:0 1px 2px rgba(255,255,255,0.9);">BIỂN ĐÔNG</div>`,
        iconSize: [140, 18],
        iconAnchor: [70, 9]
      })
      L.marker([13.5, 113.2], {
        pane: MAP_PANES.ISLAND_LABEL,
        icon: seaIcon,
        interactive: false
      }).addTo(layerGroup)
    }

    // 3. Nhãn các đô thị chính của Việt Nam bằng Tiếng Việt
    for (const city of VIETNAMESE_CITY_LABELS) {
      if (currentZoom < city.minZoom || currentZoom > 11) continue
      const cityIcon = L.divIcon({
        className: 'velobus-map-text-label',
        html: `<div style="white-space:nowrap;text-align:center;color:#1e293b;font-size:10px;font-weight:700;text-shadow:0 1px 2px rgba(255,255,255,0.95),0 -1px 2px rgba(255,255,255,0.95);">${city.name}</div>`,
        iconSize: [110, 16],
        iconAnchor: [55, 8]
      })
      L.marker(city.coords, {
        pane: MAP_PANES.ISLAND_LABEL,
        icon: cityIcon,
        interactive: false
      }).addTo(layerGroup)
    }
  }

  syncByZoom()
  map.on('zoomend', syncByZoom)

  return {
    layerGroup,
    cleanup: () => {
      if (typeof map.off === 'function') {
        map.off('zoomend', syncByZoom)
      }
      layerGroup.clearLayers()
    }
  }
}
