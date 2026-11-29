<script setup>
import { computed, ref } from 'vue'
import { Check, Lock, X, Info } from 'lucide-vue-next'

const props = defineProps({
  seats: {
    type: Array,
    default: () => []
  },
  availabilityMap: {
    type: Object,
    default: () => ({})
  },
  selectedSeats: {
    type: Array,
    default: () => []
  },
  heldSeats: {
    type: Array,
    default: () => []
  },
  unavailableSeats: {
    type: Array,
    default: () => []
  },
  basePrice: {
    type: Number,
    default: 0
  },
  maxSelectable: {
    type: Number,
    default: 10
  },
  readonly: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['toggle-seat'])

// Active Deck Tab: 'LOWER' or 'UPPER' (only used when explicit decks exist)
const activeDeck = ref('LOWER')

// Physical seat normalization from backend SeatDto:
// { id, tripId, seatNumber, seatType, priceMultiplier, finalPrice }
// PRE-05: Remove A/B floor inference unless explicitly provided in seat metadata.
const normalizedSeats = computed(() => {
  return (props.seats || []).map(s => {
    const code = s.seatNumber || s.seatCode || s.code || ''
    const price = Number(s.finalPrice) || Number(s.price) || props.basePrice || 0
    let deck = null
    if (s.deck) {
      const d = String(s.deck).toUpperCase()
      if (d === 'LOWER' || d === 'UPPER' || d === 'SINGLE') {
        deck = d
      }
    }
    return {
      id: s.id,
      code,
      deck,
      seatType: s.seatType || 'STANDARD',
      priceMultiplier: s.priceMultiplier || 1.0,
      price,
      rawStatus: (s.status || '').toUpperCase()
    }
  })
})

const hasMultipleDecks = computed(() => {
  const hasLower = normalizedSeats.value.some(s => s.deck === 'LOWER')
  const hasUpper = normalizedSeats.value.some(s => s.deck === 'UPPER')
  return hasLower && hasUpper
})

const lowerDeckSeats = computed(() => {
  if (!hasMultipleDecks.value) return normalizedSeats.value
  return normalizedSeats.value.filter(s => s.deck === 'LOWER')
})

const upperDeckSeats = computed(() => {
  return normalizedSeats.value.filter(s => s.deck === 'UPPER')
})

/**
 * Seat State Priority Rules:
 * 1. HELD_BY_ME: In active booking held by current passenger
 * 2. CONFIRMED_UNAVAILABLE: In unavailableSeats (conflict), OR backend availability is SOLD/HELD, OR raw status
 * 3. SELECTED: Current passenger booking intent
 * 4. AVAILABLE: Backend availability confirms AVAILABLE
 * 5. UNVERIFIED: Catalog seat existence (availability verified upon hold)
 */
function getSeatStatus(seat) {
  const code = seat.code
  if (props.heldSeats.includes(code)) return 'HELD_BY_ME'
  if (props.unavailableSeats.includes(code)) return 'CONFIRMED_UNAVAILABLE'

  const avail = props.availabilityMap?.[code]
  if (avail === 'SOLD' || avail === 'HELD') {
    return 'CONFIRMED_UNAVAILABLE'
  }
  if (['BOOKED', 'SOLD', 'CONFIRMED', 'UNAVAILABLE', 'HELD_BY_OTHER'].includes(seat.rawStatus)) {
    return 'CONFIRMED_UNAVAILABLE'
  }
  if (props.selectedSeats.includes(code)) return 'SELECTED'
  if (avail === 'AVAILABLE') return 'AVAILABLE'
  return 'UNVERIFIED'
}

function handleSeatClick(seat) {
  if (props.readonly) return
  const status = getSeatStatus(seat)
  if (status === 'CONFIRMED_UNAVAILABLE') return
  emit('toggle-seat', seat.code)
}

const currentDeckSeats = computed(() => (!hasMultipleDecks.value || activeDeck.value === 'LOWER' ? lowerDeckSeats.value : upperDeckSeats.value))

const statusLabels = {
  AVAILABLE: 'còn trống',
  UNVERIFIED: 'có thể chọn',
  SELECTED: 'đang chọn',
  HELD_BY_ME: 'bạn đang giữ',
  CONFIRMED_UNAVAILABLE: 'không khả dụng'
}

function seatClass(seat) {
  switch (getSeatStatus(seat)) {
    case 'SELECTED':
      return 'vb-seat--selected'
    case 'HELD_BY_ME':
      return 'vb-seat--held'
    case 'CONFIRMED_UNAVAILABLE':
      return 'vb-seat--taken'
    default:
      return 'vb-seat--free'
  }
}

function formatCurrency(val) {
  if (val === undefined || val === null) return '0'
  return Number(val).toLocaleString('vi-VN')
}
</script>

<template>
  <div class="bg-card text-card-foreground rounded-2xl border border-border p-4 sm:p-6 space-y-5">
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div>
        <h3 class="text-lg font-bold tracking-[-0.015em] text-foreground">Sơ đồ chỗ ngồi</h3>
        <p class="text-sm text-muted-foreground mt-0.5">
          Chọn chỗ trên sơ đồ xe · tối đa {{ maxSelectable }} chỗ mỗi lần đặt
        </p>
      </div>

      <div v-if="hasMultipleDecks" role="tablist" aria-label="Chọn tầng" class="inline-flex rounded-[12px] bg-secondary p-1 self-start sm:self-auto">
        <button
          type="button"
          role="tab"
          :aria-selected="activeDeck === 'LOWER'"
          data-testid="deck-tab-lower"
          @click="activeDeck = 'LOWER'"
          :class="[ 'h-9 px-4 text-sm font-semibold rounded-[9px] transition-all duration-200', activeDeck === 'LOWER' ? 'bg-background text-foreground shadow-xs' : 'text-muted-foreground hover:text-foreground' ]"
        >
          Tầng Dưới
        </button>
        <button
          type="button"
          role="tab"
          :aria-selected="activeDeck === 'UPPER'"
          data-testid="deck-tab-upper"
          @click="activeDeck = 'UPPER'"
          :class="[ 'h-9 px-4 text-sm font-semibold rounded-[9px] transition-all duration-200', activeDeck === 'UPPER' ? 'bg-background text-foreground shadow-xs' : 'text-muted-foreground hover:text-foreground' ]"
        >
          Tầng Trên
        </button>
      </div>
    </div>

    <div class="flex flex-wrap items-center gap-x-5 gap-y-2 text-[13px] text-muted-foreground">
      <span class="inline-flex items-center gap-2"><span class="vb-seat-dot vb-seat--free"></span>Còn trống</span>
      <span class="inline-flex items-center gap-2"><span class="vb-seat-dot vb-seat--selected"></span>Đang chọn</span>
      <span class="inline-flex items-center gap-2"><span class="vb-seat-dot vb-seat--held"></span>Bạn đang giữ</span>
      <span class="inline-flex items-center gap-2"><span class="vb-seat-dot vb-seat--taken"></span>Đã bán / đang giữ</span>
    </div>

    <div class="relative rounded-[22px] sm:rounded-[28px] border border-border bg-muted/50 p-3 sm:p-7 flex flex-col items-center">
      <div class="mb-5 flex w-full max-w-lg items-center justify-between text-[11px] font-semibold uppercase tracking-[0.1em] text-muted-foreground">
        <span>{{ hasMultipleDecks ? (activeDeck === 'LOWER' ? 'Tầng dưới' : 'Tầng trên') : 'Khoang xe' }}</span>
        <span class="inline-flex items-center gap-1.5">
          Đầu xe
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="12" cy="12" r="9" /><circle cx="12" cy="12" r="2.5" /><path d="M12 14.5V21M9.6 11.2 3.3 9.5M14.4 11.2l6.3-1.7" /></svg>
        </span>
      </div>

      <div v-if="normalizedSeats.length === 0" class="py-12 text-center text-sm text-muted-foreground" data-testid="deck-empty">
        Không có dữ liệu chỗ ngồi cho chuyến xe này.
      </div>

      <div
        v-else
        class="w-full max-w-lg"
        :data-testid="!hasMultipleDecks || activeDeck === 'LOWER' ? 'seat-grid-lower' : 'seat-grid-upper'"
      >
        <div class="grid grid-cols-3 sm:grid-cols-4 gap-2.5 sm:gap-3">
          <button
            v-for="seat in currentDeckSeats"
            :key="seat.code"
            type="button"
            :data-testid="'seat-' + seat.code"
            :disabled="getSeatStatus(seat) === 'CONFIRMED_UNAVAILABLE' || readonly"
            @click="handleSeatClick(seat)"
            :class="['vb-seat group', seatClass(seat)]"
            :aria-pressed="getSeatStatus(seat) === 'SELECTED'"
            :aria-label="`Chỗ ${seat.code}, ${statusLabels[getSeatStatus(seat)] || getSeatStatus(seat)}`"
          >
            <span class="vb-seat-head" aria-hidden="true"></span>
            <span class="text-[15px] font-bold tabular-nums tracking-[-0.01em]">{{ seat.code }}</span>
            <span class="vb-seat-price text-[11px] font-medium tabular-nums">{{ formatCurrency(seat.price) }}đ</span>

            <span v-if="getSeatStatus(seat) === 'HELD_BY_ME'" class="absolute right-1.5 top-1.5" title="Chỗ của bạn đã được giữ">
              <Lock class="w-3 h-3" />
            </span>
            <span v-else-if="getSeatStatus(seat) === 'CONFIRMED_UNAVAILABLE'" class="absolute right-1.5 top-1.5" title="Không khả dụng">
              <X class="w-3 h-3" />
            </span>
            <span v-else-if="getSeatStatus(seat) === 'SELECTED'" class="absolute right-1.5 top-1.5">
              <Check class="w-3 h-3 stroke-[3]" />
            </span>
          </button>
        </div>
      </div>
    </div>

    <div class="flex items-start gap-2.5 rounded-xl bg-muted/60 px-3.5 py-3 text-[13px] text-muted-foreground" data-testid="seat-contract-notice">
      <Info class="w-4 h-4 text-foreground/70 shrink-0 mt-0.5" />
      <div>
        <span class="font-semibold text-foreground">Xác thực tính khả dụng: </span>
        Tình trạng chỗ thực tế sẽ được hệ thống kiểm tra và xác nhận khi quý khách bấm 'Giữ Chỗ'.
      </div>
    </div>
  </div>
</template>

<style scoped>
.vb-seat {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  height: 78px;
  width: 100%;
  padding: 14px 6px 8px;
  border-radius: 14px 14px 10px 10px;
  border: 1.5px solid var(--input);
  background: var(--background);
  color: var(--foreground);
  user-select: none;
  cursor: pointer;
  transition: transform .2s cubic-bezier(.2, .7, .2, 1), border-color .2s, background-color .2s, box-shadow .2s, color .2s;
}
.vb-seat:focus-visible { outline: none; box-shadow: 0 0 0 4px color-mix(in srgb, var(--primary) 22%, transparent); }
.vb-seat-head {
  position: absolute;
  top: 6px;
  left: 50%;
  width: 40%;
  height: 4px;
  border-radius: 4px;
  transform: translateX(-50%);
  background: currentColor;
  opacity: .14;
}
.vb-seat-price { color: var(--muted-foreground); }

.vb-seat--free:hover { border-color: var(--primary); transform: translateY(-2px); box-shadow: 0 10px 20px -12px rgba(16, 20, 24, .3); }
.vb-seat--selected {
  background: var(--primary);
  border-color: var(--primary);
  color: var(--primary-foreground);
  box-shadow: 0 10px 24px -10px color-mix(in srgb, var(--primary) 70%, transparent);
  animation: vb-seat-pop .28s cubic-bezier(.3, 1.4, .5, 1);
}
.vb-seat--selected .vb-seat-price { color: color-mix(in srgb, var(--primary-foreground) 85%, transparent); }
.vb-seat--selected .vb-seat-head { opacity: .35; }
.vb-seat--held {
  background: color-mix(in srgb, var(--primary) 10%, var(--background));
  border-color: var(--primary);
  color: var(--primary);
}
.vb-seat--held .vb-seat-price { color: var(--primary); opacity: .8; }
.vb-seat--taken {
  background: var(--secondary);
  border-color: transparent;
  color: color-mix(in srgb, var(--muted-foreground) 70%, transparent);
  cursor: not-allowed;
}
.vb-seat--taken .vb-seat-price { opacity: .6; }
.vb-seat:disabled:not(.vb-seat--taken) { cursor: default; }

.vb-seat-dot {
  display: inline-block;
  width: 16px;
  height: 16px;
  border-radius: 5px;
  border: 1.5px solid var(--input);
  background: var(--background);
}
.vb-seat-dot.vb-seat--selected { background: var(--primary); border-color: var(--primary); animation: none; box-shadow: none; }
.vb-seat-dot.vb-seat--held { background: color-mix(in srgb, var(--primary) 12%, var(--background)); border-color: var(--primary); }
.vb-seat-dot.vb-seat--taken { background: var(--secondary); border-color: transparent; }

@keyframes vb-seat-pop { 0% { transform: scale(.92); } 100% { transform: scale(1); } }
@media (prefers-reduced-motion: reduce) {
  .vb-seat, .vb-seat--selected { animation: none; transition: none; }
}
</style>
