<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { MAP_CONFIG, MAP_PANES } from '@/modules/map/config/map.config'
import { mapFeatureFlags } from '@/modules/map/config/map-feature-flags'
import { mountVietnamMaskLayer } from '@/modules/map/layers/vietnam-mask-layer'
import { mountIslandLabelsLayer, type IslandLayerHandle } from '@/modules/map/layers/island-label-layer'

export interface MapMarker {
  id?: string | number
  lat: number
  lng: number
  title?: string
  subtitle?: string
  color?: 'primary' | 'emerald' | 'amber' | 'slate'
  badgeText?: string
}

const props = withDefaults(
  defineProps<{
    center?: [number, number]
    zoom?: number
    markers?: MapMarker[]
    polyline?: [number, number][]
    clickable?: boolean
    heightClass?: string
  }>(),
  {
    center: () => MAP_CONFIG.defaultCenter,
    zoom: MAP_CONFIG.defaultZoom,
    markers: () => [],
    polyline: () => [],
    clickable: false,
    heightClass: 'h-64'
  }
)

const emit = defineEmits<{
  (e: 'map-click', coords: { lat: number; lng: number }): void
  (e: 'marker-click', marker: MapMarker): void
}>()

const mapContainer = ref<HTMLElement | null>(null)
const tileLoadFailed = ref(false)
let tileErrorCount = 0
let mapInstance: L.Map | null = null
let markersLayer: L.LayerGroup | null = null
let routeLayer: L.LayerGroup | null = null
let islandLayerHandle: IslandLayerHandle | null = null
let resizeObserver: ResizeObserver | null = null

const COLOR_HEX: Record<string, string> = {
  primary: '#f97316',
  emerald: '#10b981',
  amber: '#f59e0b',
  slate: '#334155'
}

function createPinIcon(color: string = 'primary', badgeText?: string) {
  const hex = COLOR_HEX[color] || COLOR_HEX.primary
  const inner = badgeText
    ? `<span style="color:#ffffff;font-size:10px;font-weight:800;line-height:1;">${badgeText}</span>`
    : `<div style="width:7px;height:7px;border-radius:9999px;background:#ffffff;"></div>`
  return L.divIcon({
    className: 'velobus-map-pin',
    html: `<div style="width:26px;height:26px;border-radius:9999px;background:${hex};border:3px solid #ffffff;box-shadow:0 3px 10px rgba(0,0,0,0.35);display:flex;align-items:center;justify-content:center;">${inner}</div>`,
    iconSize: [26, 26],
    iconAnchor: [13, 13],
    popupAnchor: [0, -14]
  })
}

function ensurePanes(map: L.Map) {
  if (typeof map.createPane !== 'function') return
  const specs: Array<[string, number, boolean]> = [
    [MAP_PANES.MASK, 250, false],
    [MAP_PANES.BOUNDARY, 260, false],
    [MAP_PANES.ISLAND_LABEL, 350, true],
    [MAP_PANES.ROUTE, 450, false]
  ]
  for (const [name, zIndex, interactive] of specs) {
    const existing = typeof map.getPane === 'function' ? map.getPane(name) : undefined
    const pane = existing || map.createPane(name)
    if (pane) {
      pane.style.zIndex = String(zIndex)
      if (!interactive) {
        pane.style.pointerEvents = 'none'
      }
    }
  }
}

function renderLayers() {
  if (!mapInstance || !markersLayer || !routeLayer) return
  markersLayer.clearLayers()
  routeLayer.clearLayers()

  const validMarkers = (props.markers || []).filter(
    m => Number.isFinite(m.lat) && Number.isFinite(m.lng)
  )

  const boundsPoints: [number, number][] = []

  for (const m of validMarkers) {
    boundsPoints.push([m.lat, m.lng])
    const marker = L.marker([m.lat, m.lng], {
      icon: createPinIcon(m.color || 'primary', m.badgeText)
    })
    if (m.title || m.subtitle) {
      const safeTitle = String(m.title || '').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      const safeSub = String(m.subtitle || '').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      marker.bindPopup(
        `<div style="font-family:inherit;min-width:140px;">
          <div style="font-weight:700;font-size:12px;margin-bottom:2px;">${safeTitle}</div>
          ${safeSub ? `<div style="font-size:11px;opacity:0.75;">${safeSub}</div>` : ''}
        </div>`
      )
    }
    marker.on('click', () => emit('marker-click', m))
    marker.addTo(markersLayer)
  }

  if (props.polyline && props.polyline.length >= 2) {
    const isDetailedRoad = props.polyline.length > 2
    const line = L.polyline(props.polyline, {
      pane: MAP_PANES.ROUTE,
      color: '#f97316',
      weight: isDetailedRoad ? 4.5 : 3,
      opacity: isDetailedRoad ? 0.92 : 0.7,
      dashArray: isDetailedRoad ? undefined : '7, 7'
    })
    line.addTo(routeLayer)
    props.polyline.forEach(pt => boundsPoints.push(pt))
  }

  if (boundsPoints.length >= 2) {
    mapInstance.fitBounds(L.latLngBounds(boundsPoints), { padding: [36, 36], maxZoom: 14 })
  } else if (boundsPoints.length === 1) {
    mapInstance.setView(boundsPoints[0], Math.max(props.zoom, 13))
  } else {
    mapInstance.setView(props.center, props.zoom)
  }
}

onMounted(() => {
  if (!mapContainer.value) return
  mapInstance = L.map(mapContainer.value, {
    center: props.center,
    zoom: props.zoom,
    minZoom: MAP_CONFIG.minZoom,
    maxZoom: MAP_CONFIG.maxZoom,
    maxBounds: MAP_CONFIG.vietnamBounds,
    maxBoundsViscosity: MAP_CONFIG.maxBoundsViscosity,
    zoomControl: true,
    scrollWheelZoom: false
  })

  ensurePanes(mapInstance)

  const primaryTiles = L.tileLayer(MAP_CONFIG.primaryTileUrl, {
    attribution: MAP_CONFIG.primaryAttribution,
    maxNativeZoom: MAP_CONFIG.primaryTileMaxNativeZoom,
    maxZoom: MAP_CONFIG.maxZoom,
    noWrap: true
  })
  primaryTiles.on('tileload', () => {
    tileErrorCount = 0
    if (tileLoadFailed.value) {
      tileLoadFailed.value = false
    }
  })
  primaryTiles.on('tileerror', () => {
    tileErrorCount += 1
    if (tileErrorCount >= 3) {
      tileLoadFailed.value = true
    }
  })
  primaryTiles.addTo(mapInstance)

  mountVietnamMaskLayer(mapInstance, mapFeatureFlags.vietnamMask)
  if (mapFeatureFlags.customIslandLabels) {
    islandLayerHandle = mountIslandLabelsLayer(mapInstance)
  }

  routeLayer = L.layerGroup().addTo(mapInstance)
  markersLayer = L.layerGroup().addTo(mapInstance)

  mapInstance.on('click', (e: L.LeafletMouseEvent) => {
    if (props.clickable) {
      emit('map-click', {
        lat: Number(e.latlng.lat.toFixed(7)),
        lng: Number(e.latlng.lng.toFixed(7))
      })
    }
  })

  renderLayers()

  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      mapInstance?.invalidateSize()
    })
    resizeObserver.observe(mapContainer.value)
  }
})

watch(
  () => [props.markers, props.polyline, props.center, props.zoom],
  () => {
    renderLayers()
  },
  { deep: true }
)

onBeforeUnmount(() => {
  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
  if (islandLayerHandle) {
    islandLayerHandle.cleanup()
    islandLayerHandle = null
  }
  if (mapInstance) {
    mapInstance.remove()
    mapInstance = null
  }
})
</script>

<template>
  <div
    class="relative isolate z-0 overflow-hidden rounded-xl border border-border bg-muted/30 min-h-[220px]"
    :class="[heightClass, clickable ? 'cursor-crosshair' : '']"
    data-testid="leaflet-map-container"
  >
    <div ref="mapContainer" class="w-full h-full min-h-[220px] velobus-leaflet-root" />
    <div
      v-if="tileLoadFailed"
      data-testid="map-tile-warning"
      class="absolute bottom-7 left-2 right-2 sm:right-auto z-[400] px-2.5 py-1 rounded-md bg-background/90 border border-border text-[11px] text-muted-foreground shadow-xs pointer-events-none"
    >
      Không thể tải một số ô bản đồ nền. Tuyến đường và vị trí bến vẫn hoạt động bình thường.
    </div>
  </div>
</template>

<style scoped>
:deep(.velobus-map-pin),
:deep(.velobus-map-text-label) {
  background: transparent;
  border: none;
}
:global(html.dark) :deep(.leaflet-tile-pane) {
  filter: brightness(0.82) invert(1) contrast(0.9) hue-rotate(195deg) saturate(0.4);
}
</style>
