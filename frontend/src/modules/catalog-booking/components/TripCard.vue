<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { Button } from '@/components/ui/button'
import {
  Bus,
  ArrowRight,
  Armchair,
  Moon
} from 'lucide-vue-next'

const props = defineProps({
  trip: {
    type: Object,
    required: true
  }
})

const router = useRouter()

// PRE-02: Support authentic TripDto from backend without fake semantics
const displayRoute = computed(() => {
  if (props.trip.route) return props.trip.route
  const from = props.trip.departureCity || props.trip.departureStationName || 'Điểm đi'
  const to = props.trip.arrivalCity || props.trip.arrivalStationName || 'Điểm đến'
  return `${from} → ${to}`
})

const hasOperator = computed(() => !!(props.trip.operator && props.trip.operator.trim()))
const operatorName = computed(() => props.trip.operator?.trim() || '')
const tripCode = computed(() => props.trip.tripCode || (props.trip.id ? `#${props.trip.id}` : ''))

const displayCoachType = computed(() => {
  return props.trip.transportType || props.trip.coachType || 'Tiêu chuẩn'
})

const rawPrice = computed(() => {
  if (props.trip.basePrice !== undefined && props.trip.basePrice !== null) {
    const num = Number(props.trip.basePrice)
    return isNaN(num) || num <= 0 ? null : num
  }
  if (props.trip.price !== undefined && props.trip.price !== null) {
    const num = Number(props.trip.price)
    return isNaN(num) || num <= 0 ? null : num
  }
  return null
})

const formattedPrice = computed(() => {
  if (rawPrice.value !== null) {
    return rawPrice.value.toLocaleString('vi-VN')
  }
  return null
})

// PRE-02: Do NOT equate totalSeats to availableSeats or claim "Còn N chỗ"
const totalSeats = computed(() => {
  if (props.trip.totalSeats !== undefined && props.trip.totalSeats !== null) {
    const num = Number(props.trip.totalSeats)
    return isNaN(num) || num <= 0 ? null : num
  }
  return null
})

// Trip status check (SCHEDULED is open for booking)
const isScheduled = computed(() => {
  if (!props.trip.status) return true
  return props.trip.status === 'SCHEDULED'
})

function formatTime(val) {
  if (!val) return '—'
  if (typeof val === 'string' && val.length === 5 && val.includes(':')) {
    return val
  }
  try {
    const d = new Date(val)
    if (isNaN(d.getTime())) return String(val)
    return d.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', hour12: false })
  } catch (_) {
    return String(val)
  }
}

const departureTimeDisplay = computed(() => formatTime(props.trip.departureTime))
const arrivalTimeDisplay = computed(() => formatTime(props.trip.arrivalTime))

// PRE-02: Overnight arrival indicator based on actual timestamps
const isOvernight = computed(() => {
  if (!props.trip.departureTime || !props.trip.arrivalTime) return false
  try {
    const dep = new Date(props.trip.departureTime)
    const arr = new Date(props.trip.arrivalTime)
    if (isNaN(dep.getTime()) || isNaN(arr.getTime())) return false
    return arr.getDate() !== dep.getDate() || (arr.getTime() - dep.getTime() >= 20 * 3600 * 1000)
  } catch (_) {
    return false
  }
})

// Duration derived from real timestamps (falls back to the backend-provided label)
const durationText = computed(() => {
  if (props.trip.duration) return props.trip.duration
  const dep = new Date(props.trip.departureTime)
  const arr = new Date(props.trip.arrivalTime)
  if (isNaN(dep.getTime()) || isNaN(arr.getTime()) || arr <= dep) return ''
  const mins = Math.round((arr.getTime() - dep.getTime()) / 60000)
  const h = Math.floor(mins / 60)
  const m = mins % 60
  return m ? `${h}g ${String(m).padStart(2, '0')}p` : `${h} giờ`
})

function onSelectTrip() {
  if (!isScheduled.value) return
  router.push(`/trips/${props.trip.id}/seats`)
}
</script>

<template>
  <article
    class="group relative overflow-hidden rounded-2xl border border-border bg-card transition-[border-color,box-shadow,transform] duration-300 hover:border-input hover:shadow-lifted"
    :class="!isScheduled ? 'opacity-70' : ''"
    data-testid="trip-card"
  >
    <div class="flex flex-col gap-5 p-5 sm:p-6 lg:flex-row lg:items-center lg:gap-8">
      <div class="min-w-0 flex-1 space-y-4">
        <div class="flex flex-wrap items-center gap-2">
          <span v-if="hasOperator" class="inline-flex items-center rounded-full bg-foreground px-2.5 py-1 text-xs font-semibold text-background">
            {{ operatorName }}
          </span>
          <span class="inline-flex items-center rounded-full bg-muted px-2.5 py-1 font-mono text-xs font-medium text-muted-foreground">
            {{ tripCode }}
          </span>
          <span class="inline-flex items-center gap-1.5 text-[13px] text-muted-foreground">
            <Bus class="h-4 w-4" />
            <span>{{ displayCoachType }}</span>
          </span>
          <span v-if="trip.plate" class="font-mono text-xs font-semibold text-foreground">· {{ trip.plate }}</span>
        </div>

        <h3 class="sr-only">{{ displayRoute }}</h3>

        <div class="flex items-start gap-3 sm:items-center sm:gap-4">
          <div class="min-w-0 flex-1 sm:flex-none">
            <div class="text-[22px] sm:text-[26px] font-extrabold leading-none tracking-[-0.03em] text-foreground tabular-nums">{{ departureTimeDisplay }}</div>
            <p class="mt-1.5 line-clamp-2 text-xs sm:line-clamp-1 sm:text-[13px] text-muted-foreground">
              {{ trip.departureStationName || trip.departureCity || 'Điểm xuất phát' }}
            </p>
          </div>

          <div class="flex w-14 flex-none flex-col items-center gap-1.5 pt-2 sm:w-auto sm:min-w-[80px] sm:flex-1 sm:px-1 sm:pt-0">
            <span v-if="durationText" class="text-xs font-medium text-muted-foreground">{{ durationText }}</span>
            <div class="relative flex w-full items-center">
              <span class="h-2 w-2 flex-none rounded-full border-2 border-foreground bg-background"></span>
              <span class="h-0.5 flex-1 vb-dashed-line"></span>
              <span class="h-2 w-2 flex-none rounded-full bg-primary"></span>
            </div>
          </div>

          <div class="min-w-0 flex-1 text-right sm:flex-none">
            <div class="relative inline-flex items-center justify-end gap-1.5 text-[22px] sm:text-[26px] font-extrabold leading-none tracking-[-0.03em] text-foreground tabular-nums">
              <span>{{ arrivalTimeDisplay }}</span>
              <span
                v-if="isOvernight"
                class="absolute -right-1 -top-3.5 inline-flex items-center gap-0.5 rounded-full bg-status-warning-bg px-1.5 py-0.5 text-[11px] font-semibold leading-none tracking-normal text-status-warning sm:static"
                title="Đến nơi vào ngày hôm sau"
              >
                <Moon class="h-2.5 w-2.5" />+1<span class="hidden sm:inline"> ngày</span>
              </span>
            </div>
            <p class="mt-1.5 line-clamp-2 text-xs sm:line-clamp-1 sm:text-[13px] text-muted-foreground">
              {{ trip.arrivalStationName || trip.arrivalCity || 'Điểm kết thúc' }}
            </p>
          </div>
        </div>
      </div>

      <div class="flex items-center justify-between gap-4 border-t border-dashed border-border pt-4 lg:w-[220px] lg:flex-none lg:flex-col lg:items-stretch lg:border-l lg:border-t-0 lg:pl-8 lg:pt-0">
        <div class="lg:text-right">
          <span class="block text-xs text-muted-foreground">Giá vé từ</span>
          <div v-if="formattedPrice" class="text-[22px] font-extrabold tracking-[-0.02em] text-foreground tabular-nums">
            {{ formattedPrice }}<span class="ml-0.5 text-sm font-bold text-muted-foreground">đ</span>
          </div>
          <div v-else class="text-base font-semibold text-muted-foreground">Liên hệ</div>
          <span class="mt-1 inline-flex items-center gap-1 text-xs text-muted-foreground lg:justify-end" data-testid="trip-capacity">
            <Armchair class="h-3.5 w-3.5" />
            {{ totalSeats ? `Sức chứa ${totalSeats} chỗ` : 'Kiểm tra chỗ trống' }}
          </span>
        </div>

        <Button
          type="button"
          :disabled="!isScheduled"
          data-testid="btn-select-trip"
          class="h-11 gap-1.5 px-5"
          @click="onSelectTrip"
        >
          <span>{{ isScheduled ? 'Chọn Chỗ' : 'Không khả dụng' }}</span>
          <ArrowRight v-if="isScheduled" class="h-4 w-4 transition-transform group-hover:translate-x-0.5" />
        </Button>
      </div>
    </div>
  </article>
</template>
