<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue
} from '@/components/ui/select'
import {
  Popover,
  PopoverContent,
  PopoverTrigger
} from '@/components/ui/popover'
import { Calendar } from '@/components/ui/calendar'
import { Button } from '@/components/ui/button'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Skeleton } from '@/components/ui/skeleton'
import {
  MapPin,
  Calendar as CalendarIcon,
  ArrowLeftRight,
  Search,
  AlertCircle
} from 'lucide-vue-next'
import { today, getLocalTimeZone, parseDate } from '@internationalized/date'

interface Station {
  id?: number | string
  code?: string
  name?: string
  city?: string
}

const props = withDefaults(
  defineProps<{
    initialDepartureCity?: string
    initialArrivalCity?: string
    initialDepartureDate?: string
    stations?: Station[]
    isLoadingStations?: boolean
    stationsError?: string | null
    compact?: boolean
  }>(),
  {
    initialDepartureCity: '',
    initialArrivalCity: '',
    initialDepartureDate: '',
    stations: () => [],
    isLoadingStations: false,
    stationsError: null,
    compact: false
  }
)

const emits = defineEmits<{
  (e: 'search', payload: { departureCity: string; arrivalCity: string; departureDate: string }): void
}>()

const timeZone = getLocalTimeZone()
const todayDate = today(timeZone)

// Model states
const departureCity = ref<string>(props.initialDepartureCity || 'Hà Nội')
const arrivalCity = ref<string>(props.initialArrivalCity || 'Đà Nẵng')

function parseInitialDate(dateStr?: string) {
  if (!dateStr || dateStr === 'ALL') return null
  try {
    return parseDate(dateStr)
  } catch (_) {
    return null
  }
}

const selectedDate = ref<any>(parseInitialDate(props.initialDepartureDate))
const isDatePickerOpen = ref(false)
const searchError = ref('')

// Watch for external query changes
watch(
  () => props.initialDepartureCity,
  (val) => {
    if (val) departureCity.value = val
  }
)
watch(
  () => props.initialArrivalCity,
  (val) => {
    if (val) arrivalCity.value = val
  }
)
watch(
  () => props.initialDepartureDate,
  (val) => {
    selectedDate.value = parseInitialDate(val)
  }
)

// PRE-04: Derive available cities purely from authentic stations without hardcoded fallbacks
const availableCities = computed(() => {
  if (!props.stations || props.stations.length === 0) return []
  const citySet = new Set<string>()
  props.stations.forEach(s => {
    if (s.city && s.city.trim()) {
      citySet.add(s.city.trim())
    }
  })
  return Array.from(citySet).sort()
})

// Auto-select first two distinct cities if not set
watch(
  availableCities,
  (cities) => {
    if (cities.length >= 2) {
      if (!departureCity.value || !cities.includes(departureCity.value)) {
        departureCity.value = cities[0]
      }
      if (!arrivalCity.value || !cities.includes(arrivalCity.value)) {
        arrivalCity.value = cities[1]
      }
    }
  },
  { immediate: true }
)

function handleSwap() {
  searchError.value = ''
  const tmp = departureCity.value
  departureCity.value = arrivalCity.value
  arrivalCity.value = tmp
}

function formatDateDisplay(d: any) {
  if (!d) return 'Tất cả các ngày'
  const day = String(d.day).padStart(2, '0')
  const month = String(d.month).padStart(2, '0')
  const year = d.year
  return `${day}/${month}/${year}`
}

function clearSelectedDate() {
  selectedDate.value = null
  isDatePickerOpen.value = false
  searchError.value = ''
}

function handleDateSelect(val: any) {
  selectedDate.value = val
  isDatePickerOpen.value = false
  searchError.value = ''
}

/** Prefill a route from outside (e.g. quick-pick chips on the landing page). */
function setRoute(from: string, to: string) {
  searchError.value = ''
  departureCity.value = from
  arrivalCity.value = to
}

defineExpose({ setRoute, availableCities })

function validateAndSubmit() {
  searchError.value = ''

  if (!departureCity.value || !departureCity.value.trim()) {
    searchError.value = 'Vui lòng chọn nơi xuất phát'
    return
  }

  if (!arrivalCity.value || !arrivalCity.value.trim()) {
    searchError.value = 'Vui lòng chọn nơi đến'
    return
  }

  if (departureCity.value.trim().toLowerCase() === arrivalCity.value.trim().toLowerCase()) {
    searchError.value = 'Điểm đi và điểm đến không được trùng nhau. Vui lòng chọn lộ trình khác.'
    return
  }

  let isoDate = ''
  if (selectedDate.value) {
    // PRE-04: Validate departure date is not in the past (Timezone-safe)
    isoDate = selectedDate.value.toString()
    const todayIso = todayDate.toString()
    if (isoDate < todayIso) {
      searchError.value = 'Ngày khởi hành không được ở trong quá khứ'
      return
    }
  }

  emits('search', {
    departureCity: departureCity.value.trim(),
    arrivalCity: arrivalCity.value.trim(),
    departureDate: isoDate
  })
}
</script>

<template>
  <div class="space-y-3" data-testid="trip-search-form">
    <Alert v-if="searchError" variant="destructive" class="py-2.5 px-3" data-testid="search-validation-error">
      <AlertCircle class="h-4 w-4 shrink-0 text-destructive" />
      <AlertDescription class="text-sm font-medium">
        {{ searchError }}
      </AlertDescription>
    </Alert>

    <div v-if="isLoadingStations" class="flex flex-wrap gap-2.5">
      <Skeleton class="h-[68px] flex-[2_1_420px] rounded-[14px]" />
      <Skeleton class="h-[68px] flex-[1_1_180px] rounded-[14px]" />
      <Skeleton class="h-[68px] flex-[0_0_160px] rounded-[14px]" />
    </div>

    <Alert v-if="stationsError" variant="destructive" class="py-2.5 px-3 mb-3">
      <AlertCircle class="h-4 w-4 shrink-0" />
      <AlertDescription class="text-sm">
        Lỗi tải danh mục bến xe: {{ stationsError }}
      </AlertDescription>
    </Alert>

    <form v-if="!isLoadingStations" @submit.prevent="validateAndSubmit" class="flex flex-wrap items-stretch gap-2.5">
      <div class="flex flex-[2_1_420px] items-center gap-2 min-w-0">
        <div class="vb-field flex-1">
          <label for="departure-city-select" class="vb-field-label">
            <MapPin class="w-3.5 h-3.5" />
            <span>Nơi xuất phát</span>
          </label>
          <Select v-model="departureCity">
            <SelectTrigger
              id="departure-city-select"
              data-testid="departure-city-select"
              class="vb-field-control"
            >
              <SelectValue placeholder="Chọn thành phố đi" />
            </SelectTrigger>
            <SelectContent class="max-h-72">
              <SelectItem v-for="city in availableCities" :key="'dep-' + city" :value="city">
                {{ city }}
              </SelectItem>
            </SelectContent>
          </Select>
        </div>

        <button
          type="button"
          class="group grid h-11 w-11 flex-none place-items-center rounded-full border border-border bg-background shadow-xs transition-[border-color,transform] duration-300 hover:border-primary hover:rotate-180 focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-primary/20"
          @click="handleSwap"
          title="Đổi chiều điểm đi và điểm đến"
          aria-label="Đổi chiều điểm đi và điểm đến"
        >
          <ArrowLeftRight class="w-4 h-4 text-foreground" />
        </button>

        <div class="vb-field flex-1">
          <label for="arrival-city-select" class="vb-field-label">
            <MapPin class="w-3.5 h-3.5" />
            <span>Nơi đến</span>
          </label>
          <Select v-model="arrivalCity">
            <SelectTrigger
              id="arrival-city-select"
              data-testid="arrival-city-select"
              class="vb-field-control"
            >
              <SelectValue placeholder="Chọn thành phố đến" />
            </SelectTrigger>
            <SelectContent class="max-h-72">
              <SelectItem v-for="city in availableCities" :key="'arr-' + city" :value="city">
                {{ city }}
              </SelectItem>
            </SelectContent>
          </Select>
        </div>
      </div>

      <div class="vb-field flex-[1_1_180px]">
        <span class="vb-field-label">
          <CalendarIcon class="w-3.5 h-3.5" />
          <span>Ngày khởi hành</span>
        </span>
        <Popover v-model:open="isDatePickerOpen">
          <PopoverTrigger as-child>
            <button
              type="button"
              data-testid="departure-datepicker-trigger"
              class="vb-field-control flex items-center text-left tabular-nums"
              aria-label="Chọn ngày khởi hành"
            >
              {{ formatDateDisplay(selectedDate) }}
            </button>
          </PopoverTrigger>
          <PopoverContent class="w-auto p-0" align="start">
            <Calendar
              v-model="selectedDate"
              :min-value="(todayDate as any)"
              @update:model-value="handleDateSelect"
            />
            <div class="border-t border-border p-2 flex justify-between items-center bg-muted/20">
              <span class="text-[11px] text-muted-foreground px-1">Không giới hạn 1 ngày</span>
              <Button
                type="button"
                variant="ghost"
                size="sm"
                class="h-7 px-2 text-xs font-semibold text-primary"
                data-testid="clear-departure-date-btn"
                @click="clearSelectedDate"
              >
                Tất cả các ngày
              </Button>
            </div>
          </PopoverContent>
        </Popover>
      </div>

      <Button
        type="submit"
        size="lg"
        data-testid="btn-search-trips"
        :class="['h-auto min-h-[64px] flex-[1_0_auto] lg:flex-none rounded-[14px] px-7 text-[15px]', compact ? 'min-h-[60px]' : '']"
      >
        <Search class="w-[18px] h-[18px]" />
        <span>Tìm Chuyến Xe</span>
      </Button>
    </form>
  </div>
</template>

<style scoped>
.vb-field {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  padding: 10px 14px 8px;
  border-radius: 14px;
  background: var(--muted);
  border: 1px solid transparent;
  transition: border-color .2s, background-color .2s, box-shadow .2s;
}
.vb-field:hover { border-color: var(--border); }
.vb-field:focus-within {
  background: var(--background);
  border-color: var(--primary);
  box-shadow: 0 0 0 4px color-mix(in srgb, var(--primary) 14%, transparent);
}
.vb-field-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: .01em;
  color: var(--muted-foreground);
}
.vb-field-label :deep(svg) { color: var(--primary); }
.vb-field :deep(.vb-field-control) {
  height: 28px;
  width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  box-shadow: none;
  font-size: 16px;
  font-weight: 600;
  color: var(--foreground);
  cursor: pointer;
  outline: none;
}
.vb-field :deep(.vb-field-control:focus) { box-shadow: none; border: 0; }
</style>
