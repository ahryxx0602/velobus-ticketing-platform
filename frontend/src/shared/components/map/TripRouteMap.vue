<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { MapPin, Navigation, Loader2, RefreshCw, AlertTriangle } from 'lucide-vue-next'
import LeafletMap, { type MapMarker } from './LeafletMap.vue'
import { mapFeatureFlags } from '@/modules/map/config/map-feature-flags'
import { defaultOsrmAdapter } from '@/modules/map/routing/osrm.adapter'
import { toLeafletLatLngs } from '@/modules/map/routing/route-normalizer'
import { haversineDistanceMeters } from '@/modules/map/routing/waypoint-validator'
import { RoutingError } from '@/modules/map/routing/route-error'
import type { RouteWaypoint } from '@/modules/map/routing/routing.interface'

export interface RouteStationPoint {
  code?: string
  name?: string
  city?: string
  latitude?: number | null
  longitude?: number | null
}

const props = withDefaults(
  defineProps<{
    departure?: RouteStationPoint | null
    arrival?: RouteStationPoint | null
    waypoints?: RouteStationPoint[]
    heightClass?: string
  }>(),
  {
    departure: null,
    arrival: null,
    waypoints: () => [],
    heightClass: 'h-64 sm:h-72'
  }
)

function isValidPoint(pt?: RouteStationPoint | null): pt is RouteStationPoint & { latitude: number; longitude: number } {
  if (!pt || pt.latitude == null || pt.longitude == null) return false
  const lat = Number(pt.latitude)
  const lng = Number(pt.longitude)
  return Number.isFinite(lat) && Number.isFinite(lng)
}

const hasValidCoords = computed(() => isValidPoint(props.departure) && isValidPoint(props.arrival))

const haversineKm = computed(() => {
  if (!hasValidCoords.value) return null
  const meters = haversineDistanceMeters(
    Number(props.departure!.latitude),
    Number(props.departure!.longitude),
    Number(props.arrival!.latitude),
    Number(props.arrival!.longitude)
  )
  return Math.round(meters / 1000)
})

const validStops = computed<RouteStationPoint[]>(() => {
  if (!hasValidCoords.value) return []
  const middle = mapFeatureFlags.waypointRouting
    ? (props.waypoints || []).filter(isValidPoint)
    : []
  return [props.departure!, ...middle, props.arrival!]
})

const markers = computed<MapMarker[]>(() => {
  if (!hasValidCoords.value) return []
  const list: MapMarker[] = []
  const stops = validStops.value
  stops.forEach((st, idx) => {
    const isOrigin = idx === 0
    const isDest = idx === stops.length - 1
    list.push({
      id: st.code || `stop-${idx}`,
      lat: Number(st.latitude),
      lng: Number(st.longitude),
      title: isOrigin
        ? `Điểm đi: ${st.name || st.code || 'Bến xuất phát'}`
        : isDest
          ? `Điểm đến: ${st.name || st.code || 'Bến đến'}`
          : `Trạm dừng #${idx}: ${st.name || st.code || ''}`,
      subtitle: st.city || '',
      color: isOrigin ? 'emerald' : isDest ? 'primary' : 'amber',
      badgeText: !isOrigin && !isDest ? String(idx) : undefined
    })
  })
  return list
})

const routePolyline = ref<[number, number][]>([])
const roadDistanceKm = ref<number | null>(null)
const roadDurationMinutes = ref<number | null>(null)
const isRoadRoute = ref(false)
const isResolvingRoute = ref(false)
const routeErrorMsg = ref<string | null>(null)
let activeController: AbortController | null = null

const formattedDuration = computed(() => {
  if (!roadDurationMinutes.value || roadDurationMinutes.value <= 0) return ''
  const hrs = Math.floor(roadDurationMinutes.value / 60)
  const mins = roadDurationMinutes.value % 60
  if (hrs === 0) return `${mins} phút`
  if (mins === 0) return `${hrs} giờ`
  return `${hrs} giờ ${mins} phút`
})

async function resolveRouteLine() {
  if (activeController) {
    activeController.abort()
    activeController = null
  }
  routeErrorMsg.value = null

  if (!hasValidCoords.value) {
    routePolyline.value = []
    roadDistanceKm.value = null
    roadDurationMinutes.value = null
    isRoadRoute.value = false
    return
  }

  const fallbackPoints: [number, number][] = validStops.value.map(s => [
    Number(s.latitude),
    Number(s.longitude)
  ])
  routePolyline.value = fallbackPoints
  roadDistanceKm.value = haversineKm.value
  roadDurationMinutes.value = null
  isRoadRoute.value = false

  if (!mapFeatureFlags.osrmRouting) {
    return
  }

  const waypointsReq: RouteWaypoint[] = validStops.value.map((s, idx) => ({
    id: String(s.code || `wp-${idx}`),
    name: s.name || s.code || `Điểm ${idx + 1}`,
    order: idx,
    latitude: Number(s.latitude),
    longitude: Number(s.longitude)
  }))

  activeController = new AbortController()
  isResolvingRoute.value = true

  try {
    const result = await defaultOsrmAdapter.calculateRoute({
      waypoints: waypointsReq,
      profile: 'driving',
      signal: activeController.signal
    })
    routePolyline.value = toLeafletLatLngs(result.geometry)
    roadDistanceKm.value = Math.round(result.distanceMeters / 1000)
    roadDurationMinutes.value = Math.round(result.durationSeconds / 60)
    isRoadRoute.value = true
  } catch (err: any) {
    if (err instanceof RoutingError && err.code === 'ABORTED') {
      return
    }
    routeErrorMsg.value = err instanceof RoutingError ? err.message : 'Không thể tải tuyến đường bộ OSRM.'
  } finally {
    isResolvingRoute.value = false
    activeController = null
  }
}

watch(
  () => [props.departure, props.arrival, props.waypoints],
  () => {
    resolveRouteLine()
  },
  { immediate: true, deep: true }
)

onBeforeUnmount(() => {
  if (activeController) {
    activeController.abort()
    activeController = null
  }
})
</script>

<template>
  <div class="bg-card text-card-foreground rounded-2xl border border-border p-4 sm:p-5 space-y-3.5 shadow-xs" data-testid="trip-route-map-card">
    <div class="flex flex-wrap items-start justify-between gap-3">
      <div class="space-y-1">
        <div class="flex items-center gap-2">
          <Navigation class="w-4 h-4 text-primary" />
          <h3 class="text-sm font-bold text-foreground">Bản Đồ Lộ Trình Tuyến Đường</h3>
        </div>
        <p v-if="hasValidCoords" class="text-xs text-muted-foreground flex flex-wrap items-center gap-3">
          <span class="inline-flex items-center gap-1.5">
            <span class="w-2.5 h-2.5 rounded-full bg-emerald-500 inline-block"></span>
            <span>{{ departure?.name || departure?.code }}</span>
          </span>
          <span class="text-border">→</span>
          <span class="inline-flex items-center gap-1.5">
            <span class="w-2.5 h-2.5 rounded-full bg-orange-500 inline-block"></span>
            <span>{{ arrival?.name || arrival?.code }}</span>
          </span>
        </p>
      </div>

      <div v-if="roadDistanceKm !== null" class="flex flex-wrap items-center gap-2">
        <span
          v-if="isResolvingRoute"
          class="inline-flex items-center gap-1 text-[11px] text-muted-foreground"
        >
          <Loader2 class="w-3 h-3 animate-spin" />
          <span>Đang tải tuyến đường bộ...</span>
        </span>
        <span
          class="inline-flex items-center gap-1 px-3 py-1 rounded-full bg-primary/10 text-primary text-xs font-semibold tabular-nums"
          data-testid="route-distance-badge"
        >
          <template v-if="isRoadRoute">
            {{ roadDistanceKm }} km đường bộ<template v-if="formattedDuration"> · ~{{ formattedDuration }}</template>
          </template>
          <template v-else>
            ~{{ roadDistanceKm }} km (ước tính trực quan)
          </template>
        </span>
      </div>
    </div>

    <div
      v-if="routeErrorMsg && !isResolvingRoute"
      class="flex items-center justify-between gap-2 px-3 py-2 rounded-lg bg-amber-500/10 border border-amber-500/25 text-xs text-amber-700 dark:text-amber-300"
      data-testid="route-fallback-notice"
    >
      <span class="flex items-center gap-1.5">
        <AlertTriangle class="w-3.5 h-3.5 shrink-0" />
        <span>{{ routeErrorMsg }} Đang hiển thị đường nối ước tính trực quan.</span>
      </span>
      <button
        type="button"
        @click="resolveRouteLine"
        class="inline-flex items-center gap-1 font-semibold underline shrink-0"
      >
        <RefreshCw class="w-3 h-3" />
        Thử lại
      </button>
    </div>

    <LeafletMap
      v-if="hasValidCoords"
      :markers="markers"
      :polyline="routePolyline"
      :height-class="heightClass"
    />

    <div
      v-else
      data-testid="trip-route-map-fallback"
      class="rounded-xl border border-dashed border-border bg-muted/30 p-5 text-center space-y-1"
    >
      <MapPin class="w-5 h-5 text-muted-foreground mx-auto" />
      <p class="text-xs font-medium text-foreground">Chưa có tọa độ GPS cho bến đi/đến của chuyến này</p>
      <p class="text-[12px] text-muted-foreground">Quản trị viên có thể cập nhật tọa độ bến xe trong Danh Mục Bến Xe.</p>
    </div>
  </div>
</template>
