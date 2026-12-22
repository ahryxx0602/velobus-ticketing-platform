<script setup lang="ts">
import { computed } from 'vue'
import LeafletMap, { type MapMarker } from './LeafletMap.vue'

export interface StationPointItem {
  id: string | number
  code?: string
  name: string
  province?: string
  city?: string
  latitude?: number | null
  longitude?: number | null
}

const props = withDefaults(
  defineProps<{
    stations: StationPointItem[]
    selectedLat?: number | string | null
    selectedLng?: number | string | null
    selectedName?: string
    heightClass?: string
  }>(),
  {
    selectedLat: null,
    selectedLng: null,
    selectedName: '',
    heightClass: 'h-64'
  }
)

const emit = defineEmits<{
  (e: 'pick', coords: { lat: number; lng: number }): void
  (e: 'select-station', station: StationPointItem): void
}>()

const markers = computed<MapMarker[]>(() => {
  const list: MapMarker[] = []
  for (const s of props.stations || []) {
    if (s.latitude != null && s.longitude != null && Number.isFinite(Number(s.latitude)) && Number.isFinite(Number(s.longitude))) {
      list.push({
        id: s.id,
        lat: Number(s.latitude),
        lng: Number(s.longitude),
        title: s.name,
        subtitle: `${s.code || s.id} · ${s.province || s.city || ''}`,
        color: 'slate'
      })
    }
  }
  const sLat = props.selectedLat !== '' && props.selectedLat != null ? Number(props.selectedLat) : NaN
  const sLng = props.selectedLng !== '' && props.selectedLng != null ? Number(props.selectedLng) : NaN
  if (Number.isFinite(sLat) && Number.isFinite(sLng)) {
    list.push({
      id: '__selected__',
      lat: sLat,
      lng: sLng,
      title: props.selectedName || 'Vị trí đang chọn',
      subtitle: `${sLat.toFixed(5)}, ${sLng.toFixed(5)}`,
      color: 'primary'
    })
  }
  return list
})

function handleMarkerClick(m: MapMarker) {
  if (m.id === '__selected__') return
  const found = (props.stations || []).find(s => s.id === m.id)
  if (found) emit('select-station', found)
}
</script>

<template>
  <LeafletMap
    :markers="markers"
    :clickable="true"
    :height-class="heightClass"
    @map-click="emit('pick', $event)"
    @marker-click="handleMarkerClick"
  />
</template>
