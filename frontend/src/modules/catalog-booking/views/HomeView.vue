<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { catalogBookingApi } from '@/modules/catalog-booking/api'
import TripSearchForm from '../components/TripSearchForm.vue'
import { Skeleton } from '@/components/ui/skeleton'
import {
  ArrowRight,
  ShieldCheck,
  CreditCard,
  BellRing,
  Armchair,
  Check
} from 'lucide-vue-next'

const router = useRouter()

// =========================================================================
// 1. DATA LOADERS: STATIONS & ACTIVE BANNERS
// =========================================================================
const stations = ref([])
const isLoadingStations = ref(false)
const stationsError = ref(null)

const banners = ref([])
const isLoadingBanners = ref(false)
const bannersError = ref(null)

const searchFormRef = ref(null)

async function fetchStations() {
  isLoadingStations.value = true
  stationsError.value = null
  try {
    const res = await catalogBookingApi.getStations()
    const list = res?.data || res || []
    stations.value = Array.isArray(list) ? list : []
  } catch (err) {
    stationsError.value = err?.message || 'Không thể tải danh sách điểm đón/trả từ máy chủ'
    stations.value = []
  } finally {
    isLoadingStations.value = false
  }
}

async function fetchBanners() {
  isLoadingBanners.value = true
  bannersError.value = null
  try {
    const res = await catalogBookingApi.getPublicBanners(6)
    const list = res?.data || res || []
    banners.value = Array.isArray(list) ? list : []
  } catch (err) {
    bannersError.value = err?.message || 'Không thể tải biểu ngữ khuyến mãi'
    banners.value = []
  } finally {
    isLoadingBanners.value = false
  }
}

onMounted(() => {
  fetchStations()
  fetchBanners()
})

function todayIso() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

function onSearchSubmit({ departureCity, arrivalCity, departureDate }) {
  router.push({
    path: '/search',
    query: {
      departureCity,
      arrivalCity,
      departureDate,
      from: departureCity,
      to: arrivalCity,
      date: departureDate
    }
  })
}

// =========================================================================
// 2. ROUTES DERIVED FROM REAL STATION CITIES (no invented data)
// =========================================================================
const cities = computed(() => {
  const set = new Set()
  stations.value.forEach((s) => s?.city?.trim() && set.add(s.city.trim()))
  return Array.from(set).sort()
})

const cityCodes = { 'Hà Nội': 'HAN', 'Hồ Chí Minh': 'SGN', 'Đà Nẵng': 'DAD', 'Huế': 'HUI', 'Đà Lạt': 'DLI', 'Nha Trang': 'NHA', 'Hải Phòng': 'HPH', 'Cần Thơ': 'VCA' }
function cityCode(name) {
  if (cityCodes[name]) return cityCodes[name]
  return name.normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/[^A-Za-z]/g, '').slice(0, 3).toUpperCase()
}

const routePairs = computed(() => {
  const list = cities.value
  const pairs = []
  for (let i = 0; i < list.length; i++) {
    for (let j = 0; j < list.length; j++) {
      if (i !== j) pairs.push({ from: list[i], to: list[j], fromCode: cityCode(list[i]), toCode: cityCode(list[j]) })
    }
  }
  return pairs.slice(0, 6)
})

const quickPicks = computed(() => routePairs.value.filter((_, i) => i % 2 === 0).slice(0, 3))

function pickRoute(pair) {
  searchFormRef.value?.setRoute(pair.from, pair.to)
}

function openRoute(pair) {
  onSearchSubmit({ departureCity: pair.from, arrivalCity: pair.to, departureDate: todayIso() })
}

// Decorative seat map for the "how it works" illustration
const takenSeats = [0, 1, 4, 6, 7, 10, 13, 15, 18, 19]
const demoSeats = Array.from({ length: 20 }, (_, i) => (i === 11 ? 'mine' : takenSeats.includes(i) ? 'taken' : 'free'))

const features = [
  { icon: Armchair, title: 'Ghế không bao giờ bị trùng', text: 'Mỗi ghế chỉ được giữ cho một người. Nếu bạn rời trang, ghế tự trả lại cho người khác.' },
  { icon: CreditCard, title: 'Thanh toán an toàn', text: 'Cổng VNPay, mỗi giao dịch được xử lý đúng một lần — không trừ tiền hai lần.' },
  { icon: BellRing, title: 'Nhắc giờ xuất bến', text: 'Thông báo khi xe sắp chạy hoặc khi nhà xe thay đổi lịch trình.' },
  { icon: ShieldCheck, title: 'Nhà xe được xác minh', text: 'Mọi nhà xe được duyệt hồ sơ trước khi mở bán vé trên VeloBus.' }
]
</script>

<template>
  <div class="overflow-hidden">
    <!-- ================= HERO ================= -->
    <section class="relative">
      <div
        class="pointer-events-none absolute inset-x-[-200px] top-0 h-[640px] vb-dots [mask-image:radial-gradient(ellipse_60%_70%_at_70%_30%,#000_30%,transparent_75%)]"
        aria-hidden="true"
      ></div>

      <div class="relative max-w-7xl mx-auto px-4 sm:px-6 pt-12 sm:pt-20">
        <div class="flex flex-wrap items-center gap-12">
          <div class="flex-[1_1_520px] min-w-0 space-y-6">
            <div class="vb-rise inline-flex items-center gap-2 rounded-full bg-primary/10 py-1.5 pl-2 pr-3 text-[13px] font-semibold text-primary">
              <span class="h-2 w-2 rounded-full bg-primary vb-blink"></span>
              Đặt Vé Xe Khách Liên Tỉnh
            </div>
            <h1 class="vb-rise vb-delay-1 text-[clamp(42px,6vw,76px)] font-extrabold leading-[1.02] tracking-[-0.045em] text-foreground">
              Chọn đúng ghế.<br />
              <span class="text-muted-foreground/60">Lên đúng chuyến.</span>
            </h1>
            <p class="vb-rise vb-delay-2 max-w-[520px] text-lg leading-relaxed text-muted-foreground">
              So sánh giờ chạy giữa các nhà xe, xem sơ đồ ghế 2 tầng theo thời gian thực và thanh toán qua VNPay. Vé điện tử gửi thẳng về điện thoại.
            </p>
          </div>

          <!-- Floating e-ticket illustration -->
          <div class="vb-rise vb-delay-3 hidden lg:flex flex-[0_1_420px] justify-center py-5" aria-hidden="true">
            <div class="vb-float w-[380px] max-w-full rounded-3xl bg-[#101418] p-6 text-white shadow-[0_40px_80px_-30px_rgba(16,20,24,.55)] dark:ring-1 dark:ring-white/10">
              <div class="flex items-center justify-between text-xs font-semibold uppercase tracking-[0.08em] text-[#9AA1AB]">
                <span>Vé điện tử</span>
                <span class="font-mono text-white">VB-48K2Q</span>
              </div>
              <div class="mt-5 flex items-end justify-between">
                <div>
                  <div class="text-[34px] font-extrabold tracking-[-0.03em]">HAN</div>
                  <div class="text-[13px] text-[#9AA1AB]">Hà Nội · 21:30</div>
                </div>
                <div class="text-right">
                  <div class="text-[34px] font-extrabold tracking-[-0.03em]">DAD</div>
                  <div class="text-[13px] text-[#9AA1AB]">Đà Nẵng · 09:10</div>
                </div>
              </div>
              <svg viewBox="0 0 328 60" class="my-2 block h-[60px] w-full">
                <path id="vb-hero-route" d="M6 46 C 80 46, 90 12, 164 14 S 250 48, 322 30" fill="none" stroke="#2C333C" stroke-width="2" />
                <path d="M6 46 C 80 46, 90 12, 164 14 S 250 48, 322 30" fill="none" stroke="#D63F18" stroke-width="2" stroke-dasharray="6 14" class="vb-dash" />
                <circle cx="6" cy="46" r="4" fill="#fff" />
                <circle cx="322" cy="30" r="4" fill="#fff" />
                <circle r="6" fill="#D63F18">
                  <animateMotion dur="5s" repeatCount="indefinite" rotate="auto"><mpath href="#vb-hero-route" /></animateMotion>
                </circle>
              </svg>
              <div class="relative -mx-6 mt-3 grid grid-cols-3 gap-3 border-t-[1.5px] border-dashed border-[#2C333C] px-6 pt-4">
                <span class="absolute -left-2.5 -top-2.5 h-5 w-5 rounded-full bg-background"></span>
                <span class="absolute -right-2.5 -top-2.5 h-5 w-5 rounded-full bg-background"></span>
                <div><div class="text-[12px] uppercase tracking-[0.08em] text-[#9AA1AB]">Ghế</div><div class="mt-1 text-lg font-bold">B07</div></div>
                <div><div class="text-[12px] uppercase tracking-[0.08em] text-[#9AA1AB]">Tầng</div><div class="mt-1 text-lg font-bold">Trên</div></div>
                <div><div class="text-[12px] uppercase tracking-[0.08em] text-[#9AA1AB]">Loại xe</div><div class="mt-1 text-lg font-bold">Giường</div></div>
              </div>
            </div>
          </div>
        </div>

        <!-- Search card -->
        <div class="vb-rise vb-delay-4 relative z-10 mt-10 sm:mt-12 rounded-3xl border border-border bg-card p-3 sm:p-3.5 shadow-[0_30px_60px_-30px_rgba(16,20,24,.22)]">
          <div v-if="quickPicks.length" class="flex flex-wrap items-center justify-start sm:justify-end gap-2 px-1 pb-3 pt-1">
            <span class="text-[13px] font-medium text-muted-foreground">Gợi ý:</span>
            <button
              v-for="q in quickPicks"
              :key="q.from + q.to"
              type="button"
              class="inline-flex h-9 items-center gap-1.5 rounded-full border border-border bg-background px-3.5 text-sm font-medium text-foreground/80 transition-colors hover:border-foreground hover:text-foreground"
              @click="pickRoute(q)"
            >
              {{ q.from }} <ArrowRight class="h-3.5 w-3.5 text-muted-foreground" /> {{ q.to }}
            </button>
          </div>
          <TripSearchForm
            ref="searchFormRef"
            :stations="stations"
            :is-loading-stations="isLoadingStations"
            :stations-error="stationsError"
            @search="onSearchSubmit"
          />
        </div>
      </div>
    </section>

    <!-- ================= BANNERS / PROMOTIONS ================= -->
    <section class="relative -mt-16 bg-muted/60 pt-32 pb-20 sm:pb-24">
      <div class="max-w-7xl mx-auto px-4 sm:px-6">
        <div class="mb-9 flex flex-wrap items-end justify-between gap-4">
          <div>
            <p class="text-[13px] font-bold uppercase tracking-[0.1em] text-primary">Ưu đãi</p>
            <h2 class="mt-2 text-[clamp(28px,3.4vw,42px)] font-extrabold leading-[1.1] tracking-[-0.035em] text-foreground">
              Ưu Đãi & Thông Tin Tuyến Xe
            </h2>
            <p class="mt-2 text-sm text-muted-foreground">Các chương trình nổi bật được cập nhật từ hệ thống đối tác nhà xe</p>
          </div>
          <span v-if="banners.length > 0" class="rounded-full border border-border bg-background px-3 py-1.5 text-[13px] font-semibold text-foreground">
            {{ banners.length }} thông tin
          </span>
        </div>

        <div v-if="isLoadingBanners" class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-5">
          <Skeleton v-for="i in 3" :key="i" class="h-[300px] w-full rounded-2xl" />
        </div>

        <div v-else-if="banners.length > 0" class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-5">
          <article
            v-for="b in banners"
            :key="b.id"
            class="group vb-lift overflow-hidden rounded-2xl border border-border bg-card"
          >
            <div v-if="b.imageUrl" class="relative aspect-[16/10] overflow-hidden bg-muted">
              <img
                :src="b.imageUrl"
                :alt="b.title"
                class="h-full w-full object-cover transition-transform duration-700 ease-out group-hover:scale-[1.05]"
                loading="lazy"
              />
              <span
                v-if="b.badge"
                class="absolute left-3 top-3 rounded-full bg-background/90 px-2.5 py-1 text-xs font-semibold text-foreground backdrop-blur"
              >
                {{ b.badge }}
              </span>
            </div>
            <div class="space-y-1.5 p-5">
              <span v-if="b.badge && !b.imageUrl" class="inline-block rounded-full bg-secondary px-2.5 py-1 text-xs font-semibold text-foreground">{{ b.badge }}</span>
              <h3 class="line-clamp-1 text-[17px] font-bold tracking-[-0.015em] text-foreground">{{ b.title }}</h3>
              <p v-if="b.description" class="line-clamp-2 text-sm leading-relaxed text-muted-foreground">{{ b.description }}</p>
            </div>
          </article>
        </div>

        <div v-else class="rounded-2xl border border-dashed border-input bg-background p-8 text-center text-sm text-muted-foreground">
          Hiện chưa có biểu ngữ hoặc chương trình khuyến mại nào từ hệ thống đối tác nhà xe.
        </div>

        <!-- Routes from real station cities -->
        <div v-if="routePairs.length" id="routes" class="mt-20">
          <div class="mb-8 flex flex-wrap items-end justify-between gap-4">
            <div>
              <p class="text-[13px] font-bold uppercase tracking-[0.1em] text-primary">Tuyến đang mở bán</p>
              <h2 class="mt-2 text-[clamp(28px,3.4vw,42px)] font-extrabold leading-[1.1] tracking-[-0.035em] text-foreground">Chọn tuyến, xem lịch chạy hôm nay</h2>
            </div>
            <router-link to="/search" class="inline-flex items-center gap-1.5 text-[15px] font-semibold text-foreground hover:text-primary">
              Xem tất cả lịch chạy <ArrowRight class="h-4 w-4" />
            </router-link>
          </div>
          <div class="grid grid-cols-1 gap-5 sm:grid-cols-2 lg:grid-cols-3">
            <button
              v-for="r in routePairs"
              :key="r.from + r.to"
              type="button"
              class="vb-ticket group relative flex flex-col gap-5 rounded-[20px] border border-border bg-card p-6 text-left transition-[transform,box-shadow,border-color] duration-300 hover:-translate-y-1 hover:border-input hover:shadow-lifted focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-primary/20"
              @click="openRoute(r)"
            >
              <div class="flex items-center gap-4">
                <div>
                  <div class="text-2xl font-extrabold tracking-[-0.03em] text-foreground">{{ r.fromCode }}</div>
                  <div class="text-[13px] text-muted-foreground">{{ r.from }}</div>
                </div>
                <div class="h-0.5 flex-1 vb-dashed-line"></div>
                <div class="text-right">
                  <div class="text-2xl font-extrabold tracking-[-0.03em] text-foreground">{{ r.toCode }}</div>
                  <div class="text-[13px] text-muted-foreground">{{ r.to }}</div>
                </div>
              </div>
              <div class="vb-perf" aria-hidden="true"></div>
              <div class="flex items-center justify-between pt-1">
                <span class="text-sm font-semibold text-foreground">Xem chuyến hôm nay</span>
                <span class="grid h-10 w-10 place-items-center rounded-full bg-muted text-foreground transition-all duration-300 group-hover:translate-x-1 group-hover:bg-primary group-hover:text-primary-foreground">
                  <ArrowRight class="h-[18px] w-[18px]" />
                </span>
              </div>
            </button>
          </div>
        </div>
      </div>
    </section>

    <!-- ================= HOW IT WORKS ================= -->
    <section id="how" class="py-20 sm:py-24">
      <div class="max-w-7xl mx-auto px-4 sm:px-6">
        <div class="mb-12 max-w-2xl">
          <p class="text-[13px] font-bold uppercase tracking-[0.1em] text-primary">Ba bước</p>
          <h2 class="mt-2 text-[clamp(28px,3.4vw,42px)] font-extrabold leading-[1.1] tracking-[-0.035em] text-foreground">
            Từ lúc tìm chuyến đến lúc cầm vé, chỉ vài phút
          </h2>
        </div>

        <div class="grid grid-cols-1 gap-5 md:grid-cols-3">
          <div class="flex flex-col overflow-hidden rounded-3xl border border-border bg-card">
            <div class="flex h-[220px] flex-col justify-center gap-2.5 bg-muted/70 p-7" aria-hidden="true">
              <div class="flex justify-between rounded-xl bg-background px-3.5 py-3 text-sm shadow-xs"><span class="font-bold">21:30 → 03:00</span><span class="text-muted-foreground">Giường 34 chỗ</span></div>
              <div class="flex justify-between rounded-xl bg-background px-3.5 py-3 text-sm ring-2 ring-primary"><span class="font-bold">22:00 → 03:40</span><span class="font-semibold text-primary">Còn 4 ghế</span></div>
              <div class="flex justify-between rounded-xl bg-background px-3.5 py-3 text-sm opacity-60 shadow-xs"><span class="font-bold">23:15 → 05:00</span><span class="text-muted-foreground">Limousine 22</span></div>
            </div>
            <div class="px-6 pb-7 pt-6">
              <div class="font-mono text-[13px] text-muted-foreground">01</div>
              <h3 class="mb-2 mt-1.5 text-xl font-bold tracking-[-0.02em] text-foreground">Tìm và so sánh</h3>
              <p class="text-[15px] leading-relaxed text-muted-foreground">Lọc theo giờ chạy, loại xe và nhà xe. Số ghế trống cập nhật liên tục.</p>
            </div>
          </div>

          <div class="flex flex-col overflow-hidden rounded-3xl border border-border bg-card">
            <div class="grid h-[220px] place-items-center bg-muted/70" aria-hidden="true">
              <div class="rounded-2xl bg-background p-4 shadow-xs">
                <div class="mb-2.5 flex justify-between text-[12px] font-semibold uppercase tracking-[0.06em] text-muted-foreground"><span>Tầng trên</span><span>Đầu xe</span></div>
                <div class="grid grid-cols-5 gap-2">
                  <span
                    v-for="(s, i) in demoSeats"
                    :key="i"
                    :class="[ 'h-[26px] w-[26px] rounded-[7px_7px_5px_5px] border-[1.5px]', s === 'mine' ? 'border-primary bg-primary vb-pulse-ring' : s === 'taken' ? 'border-transparent bg-border' : 'border-input bg-background' ]"
                  ></span>
                </div>
              </div>
            </div>
            <div class="px-6 pb-7 pt-6">
              <div class="font-mono text-[13px] text-muted-foreground">02</div>
              <h3 class="mb-2 mt-1.5 text-xl font-bold tracking-[-0.02em] text-foreground">Chọn ghế trên sơ đồ thật</h3>
              <p class="text-[15px] leading-relaxed text-muted-foreground">Sơ đồ 2 tầng đúng như trên xe. Ghế bạn chọn được giữ riêng trong lúc thanh toán.</p>
            </div>
          </div>

          <div class="flex flex-col overflow-hidden rounded-3xl border border-border bg-card">
            <div class="grid h-[220px] place-items-center bg-muted/70" aria-hidden="true">
              <div class="flex items-center gap-4 rounded-2xl bg-background p-4 shadow-xs">
                <svg width="88" height="88" viewBox="0 0 92 92" class="text-foreground"><g fill="currentColor"><rect x="6" y="6" width="24" height="24" rx="4" /><rect x="62" y="6" width="24" height="24" rx="4" /><rect x="6" y="62" width="24" height="24" rx="4" /><rect x="38" y="8" width="8" height="8" /><rect x="48" y="18" width="8" height="8" /><rect x="52" y="40" width="8" height="8" /><rect x="66" y="40" width="8" height="8" /><rect x="40" y="56" width="8" height="8" /><rect x="62" y="64" width="8" height="8" /><rect x="76" y="70" width="8" height="8" /><rect x="48" y="76" width="8" height="8" /><rect x="20" y="40" width="8" height="8" /></g><g class="fill-background"><rect x="12" y="12" width="12" height="12" /><rect x="68" y="12" width="12" height="12" /><rect x="12" y="68" width="12" height="12" /></g><rect x="38" y="38" width="8" height="8" class="fill-primary" /></svg>
                <div>
                  <div class="text-xs text-muted-foreground">Đã thanh toán qua</div>
                  <div class="text-lg font-extrabold text-foreground">VNPay</div>
                  <div class="mt-2 inline-flex items-center gap-1.5 rounded-full bg-status-success-bg px-2 py-1 text-xs font-semibold text-status-success"><Check class="h-3 w-3" stroke-width="3" />Vé đã gửi</div>
                </div>
              </div>
            </div>
            <div class="px-6 pb-7 pt-6">
              <div class="font-mono text-[13px] text-muted-foreground">03</div>
              <h3 class="mb-2 mt-1.5 text-xl font-bold tracking-[-0.02em] text-foreground">Thanh toán, nhận vé</h3>
              <p class="text-[15px] leading-relaxed text-muted-foreground">Thanh toán VNPay, nhận vé điện tử kèm mã QR và thông báo nhắc giờ xuất bến.</p>
            </div>
          </div>
        </div>

        <div class="mt-5 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <div v-for="f in features" :key="f.title" class="flex flex-col gap-3.5 rounded-[20px] bg-muted/70 p-7 transition-colors hover:bg-muted">
            <span class="grid h-11 w-11 place-items-center rounded-xl bg-background text-primary shadow-xs">
              <component :is="f.icon" class="h-[22px] w-[22px]" />
            </span>
            <h3 class="text-lg font-bold tracking-[-0.01em] text-foreground">{{ f.title }}</h3>
            <p class="text-[15px] leading-relaxed text-muted-foreground">{{ f.text }}</p>
          </div>
        </div>
      </div>
    </section>

    <!-- ================= OPERATOR CTA ================= -->
    <section id="partner" class="px-4 sm:px-6 pb-24">
      <div class="relative mx-auto flex max-w-7xl flex-wrap items-center gap-10 overflow-hidden rounded-[32px] bg-[#101418] p-[clamp(32px,6vw,72px)] text-white dark:ring-1 dark:ring-white/10">
        <svg viewBox="0 0 600 300" class="pointer-events-none absolute -right-16 -top-5 w-[640px] opacity-50" aria-hidden="true">
          <path d="M0 250 C 150 250, 180 60, 330 70 S 520 220, 600 120" fill="none" stroke="#2C333C" stroke-width="2" />
          <path d="M0 250 C 150 250, 180 60, 330 70 S 520 220, 600 120" fill="none" stroke="#D63F18" stroke-width="2" stroke-dasharray="6 14" class="vb-dash" />
        </svg>
        <div class="relative flex-[1_1_460px]">
          <p class="text-[13px] font-bold uppercase tracking-[0.1em] text-[#FF8A66]">Dành cho nhà xe</p>
          <h2 class="mb-3.5 mt-3 text-[clamp(28px,3.6vw,46px)] font-extrabold leading-[1.08] tracking-[-0.035em]">
            Lịch chạy, đội xe, tài xế và ví đối soát — trong một màn hình.
          </h2>
          <p class="max-w-[520px] text-[17px] leading-relaxed text-[#B6BCC5]">
            Mở bán vé trên VeloBus, theo dõi doanh thu từng chuyến và rút tiền về tài khoản khi chuyến hoàn tất.
          </p>
        </div>
        <div class="relative flex flex-wrap gap-3">
          <router-link
            to="/operator"
            class="inline-flex h-[54px] items-center rounded-xl bg-primary px-7 text-[15px] font-semibold text-primary-foreground shadow-glow transition-colors hover:bg-primary/90"
          >
            Vào cổng nhà xe
          </router-link>
          <router-link
            to="/login"
            class="inline-flex h-[54px] items-center rounded-xl border border-white/15 bg-white/[.08] px-6 text-[15px] font-semibold text-white transition-colors hover:bg-white/[.14]"
          >
            Đăng nhập đối tác
          </router-link>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.vb-perf {
  position: absolute;
  left: 0;
  right: 0;
  top: 104px;
  border-top: 2px dashed var(--border);
}
.vb-perf::before,
.vb-perf::after {
  content: "";
  position: absolute;
  top: -11px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: color-mix(in srgb, var(--muted) 60%, var(--background));
  border: 1px solid var(--border);
}
.vb-perf::before { left: -11px; }
.vb-perf::after { right: -11px; }
</style>
