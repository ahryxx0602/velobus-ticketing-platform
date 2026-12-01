<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import { toast } from 'vue-sonner'
import {
  Route,
  Plus,
  Ban,
  RefreshCw,
  Loader2,
  AlertCircle,
  AlertTriangle,
  Search,
  ChevronLeft,
  ChevronRight,
  X
} from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card'
import { Badge } from '@/components/ui/badge'
import {
  Select,
  SelectTrigger,
  SelectValue,
  SelectContent,
  SelectItem
} from '@/components/ui/select'
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogCancel,
  AlertDialogAction
} from '@/components/ui/alert-dialog'
import {
  Table,
  TableHeader,
  TableHead,
  TableBody,
  TableRow,
  TableCell
} from '@/components/ui/table'
import EmptyState from '@/shared/components/EmptyState.vue'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'

const props = defineProps({
  embedded: {
    type: Boolean,
    default: false
  }
})

const { hasPermission } = useAdminPermissions()

// Stations for selectors
const stations = ref([])
async function fetchStations() {
  try {
    const res = await adminApi.getStations()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (Array.isArray(data)) {
      stations.value = data.map(s => ({
        id: s.code || String(s.id),
        rawId: s.id,
        code: s.code || String(s.id),
        name: s.name,
        province: s.city || s.province || 'Việt Nam'
      }))
    }
  } catch (_) {
    stations.value = []
  }
}

// Trips State
const trips = ref([])
const tripsLoading = ref(false)
const tripsError = ref('')
const tripForm = ref({
  tripCode: '',
  departureStationId: '',
  arrivalStationId: '',
  departureTime: '',
  arrivalTime: '',
  transportType: 'BUS',
  basePrice: 400000,
  totalRows: 9,
  seatsPerRow: 4,
  vipRows: 2
})
const isSubmittingTrip = ref(false)
const tripToCancel = ref(null)

const calculatedSeats = computed(() => {
  const rows = Number(tripForm.value.totalRows) || 0
  const perRow = Number(tripForm.value.seatsPerRow) || 0
  return rows * perRow
})

async function fetchTrips() {
  if (!hasPermission('TRIP_MANAGE_CRUD')) return
  tripsLoading.value = true
  tripsError.value = ''
  try {
    const res = await adminApi.getTrips()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (Array.isArray(data)) {
      trips.value = data.map(t => ({
        id: t.id || t.tripCode,
        rawId: t.id,
        tripCode: t.tripCode,
        route: t.departureCity && t.arrivalCity
          ? `${t.departureCity} → ${t.arrivalCity}`
          : (t.departureStationName && t.arrivalStationName
              ? `${t.departureStationName} → ${t.arrivalStationName}`
              : (t.route || 'Tuyến liên tỉnh')),
        departureTime: t.departureTime ? String(t.departureTime).replace('T', ' ').substring(0, 16) : '---',
        arrivalTime: t.arrivalTime ? String(t.arrivalTime).replace('T', ' ').substring(0, 16) : '---',
        transportType: t.transportType || 'BUS',
        basePrice: Number(t.basePrice) || 0,
        totalSeats: t.totalSeats || 0,
        status: t.status || 'SCHEDULED'
      }))
    } else {
      throw new Error('Dữ liệu danh sách chuyến xe không đúng định dạng.')
    }
  } catch (err) {
    tripsError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách chuyến xe.'
    trips.value = []
  } finally {
    tripsLoading.value = false
  }
}

const tripSearchQuery = ref('')
const tripStatusFilter = ref('ALL')
const tripCurrentPage = ref(1)
const tripPageSize = ref(10)

const filteredTrips = computed(() => {
  let list = trips.value
  const query = tripSearchQuery.value.trim().toLowerCase()
  if (query) {
    list = list.filter(t =>
      (t.tripCode && t.tripCode.toLowerCase().includes(query)) ||
      (t.route && t.route.toLowerCase().includes(query)) ||
      (t.transportType && t.transportType.toLowerCase().includes(query))
    )
  }
  if (tripStatusFilter.value !== 'ALL') {
    list = list.filter(t => t.status === tripStatusFilter.value)
  }
  return list
})

watch([tripSearchQuery, tripStatusFilter, tripPageSize], () => {
  tripCurrentPage.value = 1
})

const tripTotalPages = computed(() => {
  return Math.max(1, Math.ceil(filteredTrips.value.length / tripPageSize.value))
})

const paginatedTrips = computed(() => {
  const start = (tripCurrentPage.value - 1) * tripPageSize.value
  return filteredTrips.value.slice(start, start + tripPageSize.value)
})

async function handleAddTrip() {
  if (!hasPermission('TRIP_MANAGE_CRUD')) {
    toast.error('Bạn không có quyền quản lý chuyến xe (Yêu cầu TRIP_MANAGE_CRUD).')
    return
  }

  const cleanTripCode = tripForm.value.tripCode.trim().toUpperCase()
  if (!cleanTripCode || cleanTripCode.length < 3 || cleanTripCode.length > 20) {
    toast.error('Mã chuyến xe phải từ 3 đến 20 ký tự (chữ cái, số hoặc gạch ngang).')
    return
  }

  if (!tripForm.value.departureStationId || !tripForm.value.arrivalStationId) {
    toast.error('Vui lòng chọn bến đi và bến đến.')
    return
  }

  if (Number(tripForm.value.departureStationId) === Number(tripForm.value.arrivalStationId)) {
    toast.error('Bến đi và bến đến không được trùng nhau.')
    return
  }

  if (!tripForm.value.departureTime || !tripForm.value.arrivalTime) {
    toast.error('Vui lòng chọn thời gian khởi hành và thời gian đến nơi.')
    return
  }

  const depMs = new Date(tripForm.value.departureTime).getTime()
  const arrMs = new Date(tripForm.value.arrivalTime).getTime()
  if (isNaN(depMs) || isNaN(arrMs) || arrMs <= depMs) {
    toast.error('Thời gian đến nơi phải sau thời gian khởi hành.')
    return
  }

  const price = Number(tripForm.value.basePrice)
  if (!price || price <= 0) {
    toast.error('Giá vé cơ bản phải lớn hơn 0.')
    return
  }

  const totalRows = Number(tripForm.value.totalRows)
  const seatsPerRow = Number(tripForm.value.seatsPerRow)
  const vipRows = Number(tripForm.value.vipRows)

  if (totalRows < 1 || totalRows > 60 || seatsPerRow < 1 || seatsPerRow > 10 || vipRows < 0 || vipRows > totalRows) {
    toast.error('Cấu hình số hàng ghế không hợp lệ (Tổng hàng: 1-60, Ghế/hàng: 1-10, Hàng VIP <= Tổng hàng).')
    return
  }

  const formatIso = (val) => {
    return val.length === 16 ? `${val}:00` : val
  }

  const payload = {
    tripCode: cleanTripCode,
    departureStationId: Number(tripForm.value.departureStationId),
    arrivalStationId: Number(tripForm.value.arrivalStationId),
    departureTime: formatIso(tripForm.value.departureTime),
    arrivalTime: formatIso(tripForm.value.arrivalTime),
    transportType: tripForm.value.transportType,
    basePrice: price,
    totalRows,
    seatsPerRow,
    vipRows
  }

  isSubmittingTrip.value = true
  try {
    await adminApi.createTrip(payload)
    toast.success(`Tạo mới chuyến xe ${cleanTripCode} thành công!`)
    tripForm.value = {
      tripCode: '',
      departureStationId: '',
      arrivalStationId: '',
      departureTime: '',
      arrivalTime: '',
      transportType: 'BUS',
      basePrice: 400000,
      totalRows: 9,
      seatsPerRow: 4,
      vipRows: 2
    }
    await fetchTrips()
  } catch (err) {
    const msg = err?.response?.data?.message || err?.message || 'Có lỗi xảy ra khi tạo chuyến xe.'
    toast.error(msg)
  } finally {
    isSubmittingTrip.value = false
  }
}

function confirmCancelTrip(trip) {
  tripToCancel.value = trip
}

async function executeCancelTrip() {
  if (!tripToCancel.value || !hasPermission('TRIP_MANAGE_CRUD')) return
  const trip = tripToCancel.value
  isSubmittingTrip.value = true
  try {
    const targetId = trip.rawId || trip.id
    await adminApi.cancelTrip(targetId)
    toast.success(`Đã hủy lịch trình chuyến xe ${trip.tripCode}`)
    tripToCancel.value = null
    await fetchTrips()
  } catch (err) {
    const msg = err?.response?.data?.message || err?.message || 'Không thể hủy chuyến xe do ràng buộc vé đã bán.'
    toast.error(msg)
  } finally {
    isSubmittingTrip.value = false
  }
}

onMounted(() => {
  fetchStations()
  fetchTrips()
})

defineExpose({
  fetchStations,
  fetchTrips
})
</script>

<template>
  <div :class="props.embedded ? 'space-y-4' : 'space-y-6'">
    <!-- Standalone Page Header -->
    <div v-if="!props.embedded" class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
      <div>
        <h1 class="text-xl sm:text-2xl font-bold tracking-tight text-foreground">
          Quản Lý Chuyến Xe Vận Hành
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Lập lịch, điều phối và kiểm soát trạng thái các chuyến xe trong toàn bộ mạng lưới vận tải.
        </p>
      </div>

      <Button
        variant="outline"
        size="sm"
        class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs self-start sm:self-auto"
        :disabled="tripsLoading"
        @click="fetchTrips"
      >
        <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': tripsLoading }" />
        <span>Làm Mới</span>
      </Button>
    </div>

    <!-- Trips Content -->
    <div class="grid grid-cols-1 lg:grid-cols-3 gap-6">
      <!-- Form Create Trip -->
      <Card class="border-border shadow-sm h-fit">
        <CardHeader class="pb-3 border-b border-border">
          <CardTitle class="text-sm font-bold flex items-center gap-2">
            <Route class="w-4 h-4 text-primary" />
            <span>Tạo Chuyến Xe Toàn Sàn (CreateTripCommand)</span>
          </CardTitle>
          <p class="text-[12px] text-muted-foreground mt-0.5">
            Khởi tạo chuyến xe mới với dữ liệu bến và sơ đồ ghế xác thực từ cơ sở dữ liệu.
          </p>
        </CardHeader>
        <CardContent class="p-4 space-y-3 text-xs">
          <div class="space-y-1">
            <label class="block font-semibold text-foreground">
              Mã Chuyến (Trip Code) <span class="text-destructive">*</span>
            </label>
            <Input
              v-model="tripForm.tripCode"
              data-testid="input-trip-code"
              placeholder="VD: VB-HN-DN-01"
              class="h-9 text-xs uppercase tabular-nums"
              :disabled="isSubmittingTrip"
            />
          </div>

          <!-- Station Selectors -->
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-2">
            <div class="space-y-1">
              <label class="block font-semibold text-foreground">
                Bến Đi <span class="text-destructive">*</span>
              </label>
              <Select
                v-model="tripForm.departureStationId"
                :disabled="isSubmittingTrip || stations.length === 0"
              >
                <SelectTrigger class="h-9 text-xs" data-testid="select-dep-station">
                  <SelectValue placeholder="-- Chọn bến đi --" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem
                    v-for="s in stations"
                    :key="s.rawId || s.id"
                    :value="String(s.rawId || s.id)"
                  >
                    {{ s.name }} ({{ s.province }})
                  </SelectItem>
                </SelectContent>
              </Select>
            </div>

            <div class="space-y-1">
              <label class="block font-semibold text-foreground">
                Bến Đến <span class="text-destructive">*</span>
              </label>
              <Select
                v-model="tripForm.arrivalStationId"
                :disabled="isSubmittingTrip || stations.length === 0"
              >
                <SelectTrigger class="h-9 text-xs" data-testid="select-arr-station">
                  <SelectValue placeholder="-- Chọn bến đến --" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem
                    v-for="s in stations"
                    :key="s.rawId || s.id"
                    :value="String(s.rawId || s.id)"
                  >
                    {{ s.name }} ({{ s.province }})
                  </SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>

          <!-- Departure and Arrival Datetime -->
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-2">
            <div class="space-y-1">
              <label class="block font-semibold text-foreground">
                Giờ Khởi Hành <span class="text-destructive">*</span>
              </label>
              <Input
                v-model="tripForm.departureTime"
                type="datetime-local"
                data-testid="input-dep-time"
                :disabled="isSubmittingTrip"
                class="h-9 text-xs tabular-nums"
              />
            </div>

            <div class="space-y-1">
              <label class="block font-semibold text-foreground">
                Giờ Đến Nơi <span class="text-destructive">*</span>
              </label>
              <Input
                v-model="tripForm.arrivalTime"
                type="datetime-local"
                data-testid="input-arr-time"
                :disabled="isSubmittingTrip"
                class="h-9 text-xs tabular-nums"
              />
            </div>
          </div>

          <!-- Transport Type & Base Price -->
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-2">
            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Loại Phương Tiện</label>
              <Select v-model="tripForm.transportType" :disabled="isSubmittingTrip">
                <SelectTrigger class="h-9 text-xs">
                  <SelectValue placeholder="Chọn loại phương tiện" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="BUS">Xe Khách (BUS)</SelectItem>
                  <SelectItem value="TRAIN">Tàu Hỏa (TRAIN)</SelectItem>
                  <SelectItem value="FLIGHT">Máy Bay (FLIGHT)</SelectItem>
                </SelectContent>
              </Select>
            </div>

            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Giá Vé Cơ Bản (đ)</label>
              <Input
                v-model.number="tripForm.basePrice"
                type="number"
                step="10000"
                min="10000"
                :disabled="isSubmittingTrip"
                class="h-9 text-xs tabular-nums font-bold"
              />
            </div>
          </div>

          <!-- Seating Geometry -->
          <div class="p-3 bg-muted/30 rounded-lg border border-border space-y-2">
            <span class="font-semibold text-foreground flex items-center justify-between">
              <span>Cấu Hình Sơ Đồ Ghế</span>
              <span class="text-primary font-mono font-bold">{{ calculatedSeats }} Chỗ</span>
            </span>
            <div class="grid grid-cols-3 gap-2">
              <div class="space-y-1">
                <label class="block text-[12px] text-muted-foreground">Tổng Hàng (1-60)</label>
                <Input
                  v-model.number="tripForm.totalRows"
                  type="number"
                  min="1"
                  max="60"
                  :disabled="isSubmittingTrip"
                  class="h-8 text-xs tabular-nums"
                />
              </div>
              <div class="space-y-1">
                <label class="block text-[12px] text-muted-foreground">Ghế/Hàng (1-10)</label>
                <Input
                  v-model.number="tripForm.seatsPerRow"
                  type="number"
                  min="1"
                  max="10"
                  :disabled="isSubmittingTrip"
                  class="h-8 text-xs tabular-nums"
                />
              </div>
              <div class="space-y-1">
                <label class="block text-[12px] text-muted-foreground">Hàng VIP</label>
                <Input
                  v-model.number="tripForm.vipRows"
                  type="number"
                  min="0"
                  :max="tripForm.totalRows"
                  :disabled="isSubmittingTrip"
                  class="h-8 text-xs tabular-nums"
                />
              </div>
            </div>
          </div>

          <div class="pt-2">
            <Button
              v-if="hasPermission('TRIP_MANAGE_CRUD')"
              size="sm"
              data-testid="save-trip-btn"
              :disabled="isSubmittingTrip"
              @click="handleAddTrip"
              class="w-full text-xs font-semibold"
            >
              <Loader2 v-if="isSubmittingTrip" class="w-3.5 h-3.5 mr-1 animate-spin" />
              <Plus v-else class="w-3.5 h-3.5 mr-1" />
              Tạo Chuyến Xe
            </Button>
          </div>
        </CardContent>
      </Card>

      <!-- Table Trips with Search, Filter & Pagination -->
      <div class="lg:col-span-2 space-y-3">
        <Card class="border-border shadow-sm overflow-hidden">
          <CardHeader class="p-4 border-b border-border space-y-3">
            <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <CardTitle class="text-sm font-bold text-foreground flex items-center gap-2">
                  <span>Danh Mục Tuyến & Chuyến Vận Hành ({{ trips.length }})</span>
                  <Badge v-if="filteredTrips.length !== trips.length" variant="secondary" class="text-[11px]">
                    Khớp {{ filteredTrips.length }}
                  </Badge>
                </CardTitle>
                <p class="text-[12px] text-muted-foreground mt-0.5">
                  Quản lý danh sách lịch trình, giờ xuất bến và kiểm soát trạng thái vận hành.
                </p>
              </div>
              <Button
                v-if="props.embedded"
                variant="ghost"
                size="sm"
                :disabled="tripsLoading"
                @click="fetchTrips"
                class="h-8 text-xs shrink-0 self-start sm:self-auto"
              >
                <RefreshCw class="w-3.5 h-3.5 mr-1" :class="{ 'animate-spin': tripsLoading }" /> Làm mới
              </Button>
            </div>

            <!-- Search & Filter Controls -->
            <div v-if="trips.length > 0" class="grid grid-cols-1 sm:grid-cols-12 gap-2 pt-1">
              <div class="sm:col-span-8 relative">
                <Search class="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
                <Input
                  v-model="tripSearchQuery"
                  placeholder="Tìm theo mã chuyến, lộ trình, loại xe..."
                  class="h-8 text-xs pl-8 bg-background"
                  data-testid="input-trip-search"
                />
                <button
                  v-if="tripSearchQuery"
                  @click="tripSearchQuery = ''"
                  class="absolute right-2.5 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground text-xs"
                  title="Xóa tìm kiếm"
                >
                  <X class="w-3 h-3" />
                </button>
              </div>

              <div class="sm:col-span-4">
                <Select v-model="tripStatusFilter">
                  <SelectTrigger class="h-8 text-xs" data-testid="select-trip-status-filter">
                    <SelectValue placeholder="Mọi trạng thái" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="ALL">Mọi trạng thái</SelectItem>
                    <SelectItem value="SCHEDULED">Đã lên lịch (SCHEDULED)</SelectItem>
                    <SelectItem value="RUNNING">Đang chạy (RUNNING)</SelectItem>
                    <SelectItem value="COMPLETED">Hoàn thành (COMPLETED)</SelectItem>
                    <SelectItem value="CANCELLED">Đã hủy (CANCELLED)</SelectItem>
                  </SelectContent>
                </Select>
              </div>
            </div>
          </CardHeader>

          <div v-if="tripsLoading" class="p-8 text-center text-xs text-muted-foreground">
            <Loader2 class="w-6 h-6 animate-spin mx-auto mb-2 text-primary" />
            Đang tải danh sách chuyến xe...
          </div>

          <div v-else-if="tripsError" class="p-6 text-center text-xs text-destructive space-y-2">
            <AlertCircle class="w-6 h-6 mx-auto" />
            <p>{{ tripsError }}</p>
            <Button variant="outline" size="sm" @click="fetchTrips" class="text-xs">Thử lại</Button>
          </div>

          <div v-else-if="trips.length === 0" class="p-6">
            <EmptyState title="Chưa có chuyến xe nào" description="Nhập thông tin bên trái để tạo lịch trình chuyến xe mới." />
          </div>

          <div v-else-if="filteredTrips.length === 0" class="p-8 text-center text-xs text-muted-foreground space-y-2">
            <p>Không tìm thấy chuyến xe nào khớp với tiêu chí tìm kiếm.</p>
            <Button
              variant="outline"
              size="sm"
              @click="tripSearchQuery = ''; tripStatusFilter = 'ALL'"
              class="text-xs"
            >
              Đặt lại bộ lọc
            </Button>
          </div>

          <div v-else class="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow class="bg-muted/40 hover:bg-muted/40">
                  <TableHead class="text-xs font-semibold py-2.5">Mã Tuyến</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5">Lộ Trình</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5">Giờ Khởi Hành</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5 text-right">Giá Cơ Bản</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5 text-center">Trạng Thái</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5 text-right">Thao Tác</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                <TableRow v-for="t in paginatedTrips" :key="t.id" class="hover:bg-muted/30">
                  <TableCell class="font-bold text-primary tabular-nums text-xs">
                    {{ t.tripCode }}
                  </TableCell>
                  <TableCell class="font-semibold text-foreground text-xs">
                    {{ t.route }}
                  </TableCell>
                  <TableCell class="text-muted-foreground text-xs tabular-nums">
                    {{ t.departureTime }}
                  </TableCell>
                  <TableCell class="text-right font-bold text-foreground text-xs tabular-nums">
                    {{ Number(t.basePrice).toLocaleString('vi-VN') }} đ
                  </TableCell>
                  <TableCell class="text-center text-xs">
                    <StatusBadge :status="t.status" />
                  </TableCell>
                  <TableCell class="text-right space-x-1 whitespace-nowrap text-xs">
                    <Button
                      v-if="t.status !== 'CANCELLED' && hasPermission('TRIP_MANAGE_CRUD')"
                      variant="ghost"
                      size="sm"
                      @click="confirmCancelTrip(t)"
                      class="h-7 px-2 text-xs text-status-warning hover:bg-status-warning-bg"
                    >
                      <Ban class="w-3 h-3 mr-1" /> Hủy
                    </Button>
                    <Badge v-else-if="t.status === 'CANCELLED'" variant="outline" class="text-[11px] text-muted-foreground">
                      Đã Hủy
                    </Badge>
                  </TableCell>
                </TableRow>
              </TableBody>
            </Table>
          </div>

          <!-- Trip Pagination Toolbar -->
          <div
            v-if="filteredTrips.length > 0"
            class="p-3 border-t border-border bg-muted/10 flex flex-col sm:flex-row items-center justify-between gap-2 text-xs text-muted-foreground"
            data-testid="trips-pagination"
          >
            <div class="flex items-center gap-2">
              <span>
                Hiển thị
                <strong class="text-foreground font-mono">
                  {{ (tripCurrentPage - 1) * tripPageSize + 1 }} - {{ Math.min(tripCurrentPage * tripPageSize, filteredTrips.length) }}
                </strong>
                trên tổng số <strong class="text-foreground font-mono">{{ filteredTrips.length }}</strong> chuyến xe
              </span>
              <div class="flex items-center gap-1.5 ml-2">
                <label for="trip-page-size" class="text-xs">Mỗi trang:</label>
                <Select
                  :model-value="String(tripPageSize)"
                  @update:model-value="(val) => { tripPageSize = Number(val) }"
                >
                  <SelectTrigger id="trip-page-size" class="h-7 w-16 px-2 text-xs">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="10">10</SelectItem>
                    <SelectItem value="25">25</SelectItem>
                    <SelectItem value="50">50</SelectItem>
                    <SelectItem value="100">100</SelectItem>
                  </SelectContent>
                </Select>
              </div>
            </div>

            <div class="flex items-center gap-1">
              <Button
                size="sm"
                variant="outline"
                class="h-7 text-xs"
                :disabled="tripCurrentPage <= 1"
                @click="tripCurrentPage--"
                data-testid="btn-trip-prev-page"
              >
                <ChevronLeft class="w-3.5 h-3.5 mr-0.5" /> Trước
              </Button>

              <span class="px-2 font-mono font-semibold text-foreground text-xs">
                {{ tripCurrentPage }} / {{ tripTotalPages }}
              </span>

              <Button
                size="sm"
                variant="outline"
                class="h-7 text-xs"
                :disabled="tripCurrentPage >= tripTotalPages"
                @click="tripCurrentPage++"
                data-testid="btn-trip-next-page"
              >
                Sau <ChevronRight class="w-3.5 h-3.5 ml-0.5" />
              </Button>
            </div>
          </div>
        </Card>
      </div>
    </div>

    <!-- Confirmation Dialog: Cancel Trip -->
    <AlertDialog :open="!!tripToCancel" @update:open="(val) => { if (!val) tripToCancel = null }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-status-warning">
            <AlertTriangle class="w-5 h-5" />
            Xác Nhận Hủy Lịch Trình Chuyến Xe
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-2">
            <p>
              Bạn có chắc chắn muốn hủy chuyến xe mã: <strong>{{ tripToCancel?.tripCode }}</strong> (Lộ trình: {{ tripToCancel?.route }})?
            </p>
            <p class="text-muted-foreground">
              Thao tác này sẽ chuyển trạng thái chuyến xe sang CANCELLED và ngăn chặn các giao dịch đặt chỗ mới.
            </p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isSubmittingTrip">Không Hủy</AlertDialogCancel>
          <AlertDialogAction
            :disabled="isSubmittingTrip"
            class="bg-foreground text-background hover:bg-foreground/90 text-xs"
            @click="executeCancelTrip"
          >
            <Loader2 v-if="isSubmittingTrip" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Xác Nhận Hủy Chuyến
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </div>
</template>
