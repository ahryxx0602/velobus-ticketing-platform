<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import { toast } from 'vue-sonner'
import {
  MapPin,
  Plus,
  Pencil,
  Trash2,
  RefreshCw,
  Loader2,
  AlertCircle,
  AlertTriangle,
  Save,
  Search,
  ChevronLeft,
  ChevronRight,
  X,
  RotateCcw,
  ListPlus
} from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card'
import { Badge } from '@/components/ui/badge'
import { Checkbox } from '@/components/ui/checkbox'
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter
} from '@/components/ui/dialog'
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
import StationPickerMap from '@/shared/components/map/StationPickerMap.vue'
import BulkActionBar from '@/shared/components/BulkActionBar.vue'
import BulkResultDialog from '@/shared/components/BulkResultDialog.vue'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'

const props = defineProps({
  embedded: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['stations-changed'])

const { hasPermission, isSuperAdmin } = useAdminPermissions()

const activeTab = ref('ACTIVE')
const stations = ref([])
const stationsLoading = ref(false)
const stationsError = ref('')
const trashedStations = ref([])
const trashedLoading = ref(false)
const trashedError = ref('')
const newStation = ref({ id: '', name: '', province: '', latitude: '', longitude: '' })
const editingStationId = ref(null)
const isSubmittingStation = ref(false)
const stationToDelete = ref(null)

// Multi-select & Bulk state
const selectedStationIds = ref([])
const bulkResultOpen = ref(false)
const bulkResultTitle = ref('Kết quả xử lý hàng loạt')
const bulkResultData = ref(null)
const isBulkSoftDeleteOpen = ref(false)
const hardDeleteTarget = ref(null)
const isBulkHardDeleteOpen = ref(false)
const isBulkMutating = ref(false)

// Bulk Create modal state
const isBulkCreateOpen = ref(false)
const bulkCreateRows = ref([
  { code: '', name: '', city: '', latitude: '', longitude: '' }
])
const isSubmittingBulkCreate = ref(false)

async function fetchStations() {
  if (!hasPermission('STATION_VIEW')) return
  stationsLoading.value = true
  stationsError.value = ''
  try {
    const res = await adminApi.getStations()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (Array.isArray(data)) {
      stations.value = data.map(s => ({
        id: s.code || String(s.id),
        rawId: s.id,
        code: s.code || String(s.id),
        name: s.name,
        province: s.city || s.province || 'Việt Nam',
        latitude: s.latitude ?? null,
        longitude: s.longitude ?? null,
        status: s.status || 'ACTIVE'
      }))
    } else {
      throw new Error('Dữ liệu danh mục bến xe không đúng định dạng.')
    }
  } catch (err) {
    stationsError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách bến xe.'
    stations.value = []
  } finally {
    stationsLoading.value = false
  }
}

const stationSearchQuery = ref('')
const stationProvinceFilter = ref('ALL')
const stationStatusFilter = ref('ALL')
const stationCurrentPage = ref(1)
const stationPageSize = ref(10)

const uniqueStationProvinces = computed(() => {
  const set = new Set(stations.value.map(s => s.province).filter(Boolean))
  return Array.from(set).sort((a, b) => a.localeCompare(b, 'vi'))
})

const filteredStations = computed(() => {
  let list = stations.value
  const query = stationSearchQuery.value.trim().toLowerCase()
  if (query) {
    list = list.filter(s =>
      (s.name && s.name.toLowerCase().includes(query)) ||
      (s.code && s.code.toLowerCase().includes(query)) ||
      (s.province && s.province.toLowerCase().includes(query))
    )
  }
  if (stationProvinceFilter.value !== 'ALL') {
    list = list.filter(s => s.province === stationProvinceFilter.value)
  }
  if (stationStatusFilter.value !== 'ALL') {
    list = list.filter(s => s.status === stationStatusFilter.value)
  }
  return list
})

watch([stationSearchQuery, stationProvinceFilter, stationStatusFilter, stationPageSize], () => {
  stationCurrentPage.value = 1
})

const stationTotalPages = computed(() => {
  return Math.max(1, Math.ceil(filteredStations.value.length / stationPageSize.value))
})

const paginatedStations = computed(() => {
  const start = (stationCurrentPage.value - 1) * stationPageSize.value
  return filteredStations.value.slice(start, start + stationPageSize.value)
})

async function handleAddOrUpdateStation() {
  if (!hasPermission('STATION_CREATE_UPDATE_DELETE')) {
    toast.error('Bạn không có quyền quản lý bến xe (Yêu cầu STATION_CREATE_UPDATE_DELETE).')
    return
  }
  if (!newStation.value.id.trim() || !newStation.value.name.trim()) {
    toast.error('Vui lòng nhập Mã bến xe và Tên bến xe')
    return
  }

  const cleanCode = newStation.value.id.trim().toUpperCase()
  const cleanName = newStation.value.name.trim()
  const cleanCity = newStation.value.province.trim() || 'Việt Nam'
  const rawLat = String(newStation.value.latitude ?? '').trim()
  const rawLng = String(newStation.value.longitude ?? '').trim()
  const parsedLat = rawLat !== '' && Number.isFinite(Number(rawLat)) ? Number(rawLat) : null
  const parsedLng = rawLng !== '' && Number.isFinite(Number(rawLng)) ? Number(rawLng) : null

  isSubmittingStation.value = true
  try {
    if (editingStationId.value) {
      const target = stations.value.find(s => s.id === editingStationId.value)
      const targetId = target?.rawId || editingStationId.value
      await adminApi.updateStation(targetId, {
        code: cleanCode,
        name: cleanName,
        city: cleanCity,
        latitude: parsedLat,
        longitude: parsedLng
      })
      toast.success(`Cập nhật bến xe ${cleanName} thành công`)
      editingStationId.value = null
    } else {
      await adminApi.createStation({
        code: cleanCode,
        name: cleanName,
        city: cleanCity,
        ...(parsedLat !== null ? { latitude: parsedLat } : {}),
        ...(parsedLng !== null ? { longitude: parsedLng } : {})
      })
      toast.success(`Thêm bến xe ${cleanName} thành công`)
    }
    newStation.value = { id: '', name: '', province: '', latitude: '', longitude: '' }
    await fetchStations()
    emit('stations-changed')
  } catch (err) {
    const msg = err?.response?.data?.message || err?.message || 'Có lỗi xảy ra khi lưu bến xe.'
    toast.error(msg)
  } finally {
    isSubmittingStation.value = false
  }
}

function startEditStation(station) {
  editingStationId.value = station.id
  newStation.value = {
    id: station.code || station.id,
    name: station.name,
    province: station.province || station.city,
    latitude: station.latitude != null ? String(station.latitude) : '',
    longitude: station.longitude != null ? String(station.longitude) : ''
  }
}

function cancelEditStation() {
  editingStationId.value = null
  newStation.value = { id: '', name: '', province: '', latitude: '', longitude: '' }
}

function onMapPickCoords({ lat, lng }) {
  newStation.value.latitude = String(lat)
  newStation.value.longitude = String(lng)
}

function confirmDeleteStation(station) {
  stationToDelete.value = station
}

async function executeDeleteStation() {
  if (!stationToDelete.value || !hasPermission('STATION_CREATE_UPDATE_DELETE')) return
  const target = stationToDelete.value
  isSubmittingStation.value = true
  try {
    const targetId = target.rawId || target.id
    const numId = getStationNumericId(target)
    await adminApi.deleteStation(targetId)
    selectedStationIds.value = selectedStationIds.value.filter(id => id !== numId)
    toast.success(`Đã xóa bến xe ${target.name} thành công`)
    stationToDelete.value = null
    await fetchStations()
    emit('stations-changed')
  } catch (err) {
    const msg = err?.response?.data?.message || err?.message || 'Không thể xóa bến xe do ràng buộc dữ liệu chuyến.'
    toast.error(msg)
  } finally {
    isSubmittingStation.value = false
  }
}

async function fetchTrashedStations() {
  if (!hasPermission('STATION_VIEW')) return
  trashedLoading.value = true
  trashedError.value = ''
  try {
    const res = await adminApi.getTrashedStations()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (Array.isArray(data)) {
      trashedStations.value = data.map(s => ({
        id: s.code || String(s.id),
        rawId: s.id,
        code: s.code || String(s.id),
        name: s.name,
        province: s.city || s.province || 'Việt Nam',
        latitude: s.latitude ?? null,
        longitude: s.longitude ?? null,
        status: s.status || 'INACTIVE',
        deletedAt: s.deletedAt || s.updatedAt || null
      }))
    } else {
      trashedStations.value = []
    }
  } catch (err) {
    trashedError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách bến xe trong thùng rác.'
    trashedStations.value = []
  } finally {
    trashedLoading.value = false
  }
}

function switchTab(tab) {
  activeTab.value = tab
  selectedStationIds.value = []
  if (tab === 'TRASH') {
    fetchTrashedStations()
  } else {
    fetchStations()
  }
}

function refreshCurrentTab() {
  if (activeTab.value === 'TRASH') {
    fetchTrashedStations()
  } else {
    fetchStations()
  }
}

function getStationNumericId(s) {
  return Number(s.rawId ?? s.id)
}

const currentVisibleStations = computed(() => {
  return activeTab.value === 'TRASH' ? trashedStations.value : paginatedStations.value
})

const isAllCurrentSelected = computed(() => {
  const list = currentVisibleStations.value
  if (list.length === 0) return false
  return list.every(s => selectedStationIds.value.includes(getStationNumericId(s)))
})

function toggleSelectAllCurrent(checked) {
  const list = currentVisibleStations.value
  if (checked) {
    const ids = new Set(selectedStationIds.value)
    list.forEach(s => ids.add(getStationNumericId(s)))
    selectedStationIds.value = Array.from(ids)
  } else {
    const visibleSet = new Set(list.map(s => getStationNumericId(s)))
    selectedStationIds.value = selectedStationIds.value.filter(id => !visibleSet.has(id))
  }
}

function toggleStationSelection(station, checked) {
  const numId = getStationNumericId(station)
  if (checked) {
    if (!selectedStationIds.value.includes(numId)) {
      selectedStationIds.value = [...selectedStationIds.value, numId]
    }
  } else {
    selectedStationIds.value = selectedStationIds.value.filter(id => id !== numId)
  }
}

function showBulkResult(title, res) {
  const data = res?.data?.data !== undefined ? res.data.data : res?.data
  if (data && typeof data.totalRequested === 'number') {
    bulkResultTitle.value = title
    bulkResultData.value = data
    bulkResultOpen.value = true
  } else {
    toast.success(`${title} thành công`)
  }
}

// Bulk Create Handlers
function openBulkCreateModal() {
  bulkCreateRows.value = [{ code: '', name: '', city: '', latitude: '', longitude: '' }]
  isBulkCreateOpen.value = true
}

function addBulkCreateRow() {
  bulkCreateRows.value.push({ code: '', name: '', city: '', latitude: '', longitude: '' })
}

function removeBulkCreateRow(idx) {
  if (bulkCreateRows.value.length <= 1) return
  bulkCreateRows.value.splice(idx, 1)
}

async function handleBulkCreateStations() {
  if (!hasPermission('STATION_CREATE_UPDATE_DELETE')) return
  const validItems = bulkCreateRows.value
    .filter(r => r.code.trim() && r.name.trim())
    .map(r => {
      const lat = String(r.latitude ?? '').trim()
      const lng = String(r.longitude ?? '').trim()
      return {
        code: r.code.trim().toUpperCase(),
        name: r.name.trim(),
        city: r.city.trim() || 'Việt Nam',
        ...(lat !== '' && Number.isFinite(Number(lat)) ? { latitude: Number(lat) } : {}),
        ...(lng !== '' && Number.isFinite(Number(lng)) ? { longitude: Number(lng) } : {})
      }
    })

  if (validItems.length === 0) {
    toast.error('Vui lòng nhập ít nhất 1 dòng có đầy đủ Mã bến xe và Tên bến xe')
    return
  }

  isSubmittingBulkCreate.value = true
  try {
    const res = await adminApi.bulkCreateStations(validItems)
    isBulkCreateOpen.value = false
    showBulkResult('Kết quả tạo hàng loạt bến xe', res)
    await fetchStations()
    emit('stations-changed')
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi tạo hàng loạt bến xe.')
  } finally {
    isSubmittingBulkCreate.value = false
  }
}

// Bulk Soft Delete
async function executeBulkSoftDelete() {
  if (!hasPermission('STATION_CREATE_UPDATE_DELETE') || selectedStationIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkSoftDeleteStations(selectedStationIds.value)
    isBulkSoftDeleteOpen.value = false
    selectedStationIds.value = []
    showBulkResult('Kết quả chuyển bến xe vào thùng rác', res)
    await fetchStations()
    emit('stations-changed')
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi xóa hàng loạt bến xe.')
  } finally {
    isBulkMutating.value = false
  }
}

// Single & Bulk Restore
async function handleRestoreStation(station) {
  if (!hasPermission('STATION_CREATE_UPDATE_DELETE')) return
  isBulkMutating.value = true
  try {
    const numId = getStationNumericId(station)
    await adminApi.restoreStation(numId)
    selectedStationIds.value = selectedStationIds.value.filter(id => id !== numId)
    toast.success(`Đã khôi phục bến xe ${station.name}`)
    await fetchTrashedStations()
    emit('stations-changed')
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể khôi phục bến xe.')
  } finally {
    isBulkMutating.value = false
  }
}

async function handleBulkRestoreStations() {
  if (!hasPermission('STATION_CREATE_UPDATE_DELETE') || selectedStationIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkRestoreStations(selectedStationIds.value)
    selectedStationIds.value = []
    showBulkResult('Kết quả khôi phục bến xe', res)
    await fetchTrashedStations()
    emit('stations-changed')
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi khôi phục hàng loạt bến xe.')
  } finally {
    isBulkMutating.value = false
  }
}

// Single & Bulk Hard Delete (STRICTLY SUPER ADMIN ONLY)
async function executeHardDeleteStation() {
  if (!isSuperAdmin.value || !hardDeleteTarget.value) return
  isBulkMutating.value = true
  try {
    const numId = getStationNumericId(hardDeleteTarget.value)
    await adminApi.hardDeleteStation(numId)
    selectedStationIds.value = selectedStationIds.value.filter(id => id !== numId)
    toast.success(`Đã xóa vĩnh viễn bến xe ${hardDeleteTarget.value.name}`)
    hardDeleteTarget.value = null
    await fetchTrashedStations()
    emit('stations-changed')
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể xóa vĩnh viễn bến xe.')
  } finally {
    isBulkMutating.value = false
  }
}

async function executeBulkHardDeleteStations() {
  if (!isSuperAdmin.value || selectedStationIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkHardDeleteStations(selectedStationIds.value)
    isBulkHardDeleteOpen.value = false
    selectedStationIds.value = []
    showBulkResult('Kết quả xóa vĩnh viễn bến xe', res)
    await fetchTrashedStations()
    emit('stations-changed')
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi xóa vĩnh viễn hàng loạt bến xe.')
  } finally {
    isBulkMutating.value = false
  }
}

onMounted(() => {
  fetchStations()
})
</script>

<template>
  <div :class="props.embedded ? 'space-y-4' : 'space-y-6'">
    <!-- Standalone Page Header -->
    <div v-if="!props.embedded" class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
      <div>
        <h1 class="text-xl sm:text-2xl font-bold tracking-tight text-foreground">
          Danh Mục Bến Xe Liên Tỉnh
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Quản lý danh mục các bến xe, điểm đón trả khách liên tỉnh trên toàn quốc.
        </p>
      </div>

      <div class="flex flex-wrap items-center gap-2 self-start sm:self-auto">
        <div class="inline-flex rounded-lg border border-border bg-muted/30 p-0.5">
          <Button
            size="sm"
            :variant="activeTab === 'ACTIVE' ? 'default' : 'ghost'"
            class="h-7 px-3 text-xs font-semibold"
            data-testid="tab-active"
            @click="switchTab('ACTIVE')"
          >
            Đang hoạt động
          </Button>
          <Button
            size="sm"
            :variant="activeTab === 'TRASH' ? 'default' : 'ghost'"
            class="h-7 px-3 text-xs font-semibold gap-1"
            data-testid="tab-trash"
            @click="switchTab('TRASH')"
          >
            <Trash2 class="w-3.5 h-3.5" />
            <span>Thùng rác</span>
          </Button>
        </div>

        <Button
          v-if="activeTab === 'ACTIVE' && hasPermission('STATION_CREATE_UPDATE_DELETE')"
          variant="outline"
          size="sm"
          class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs"
          data-testid="btn-bulk-create-stations"
          @click="openBulkCreateModal"
        >
          <ListPlus class="w-3.5 h-3.5" />
          <span>Thêm hàng loạt</span>
        </Button>

        <Button
          variant="outline"
          size="sm"
          class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs"
          :disabled="stationsLoading || trashedLoading"
          @click="refreshCurrentTab"
        >
          <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': stationsLoading || trashedLoading }" />
          <span>Làm Mới</span>
        </Button>
      </div>
    </div>

    <!-- Embedded Toolbar (when embedded in settings) -->
    <div v-if="props.embedded" class="flex flex-wrap items-center justify-between gap-2">
      <div class="inline-flex rounded-lg border border-border bg-muted/30 p-0.5">
        <Button
          size="sm"
          :variant="activeTab === 'ACTIVE' ? 'default' : 'ghost'"
          class="h-7 px-3 text-xs font-semibold"
          data-testid="tab-active"
          @click="switchTab('ACTIVE')"
        >
          Đang hoạt động
        </Button>
        <Button
          size="sm"
          :variant="activeTab === 'TRASH' ? 'default' : 'ghost'"
          class="h-7 px-3 text-xs font-semibold gap-1"
          data-testid="tab-trash"
          @click="switchTab('TRASH')"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Thùng rác</span>
        </Button>
      </div>

      <Button
        v-if="activeTab === 'ACTIVE' && hasPermission('STATION_CREATE_UPDATE_DELETE')"
        variant="outline"
        size="sm"
        class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs"
        data-testid="btn-bulk-create-stations"
        @click="openBulkCreateModal"
      >
        <ListPlus class="w-3.5 h-3.5" />
        <span>Thêm hàng loạt</span>
      </Button>
    </div>

    <!-- Bulk Action Bar -->
    <BulkActionBar
      :selected-count="selectedStationIds.length"
      item-label="bến xe"
      @clear="selectedStationIds = []"
    >
      <template v-if="activeTab === 'ACTIVE'">
        <Button
          v-if="hasPermission('STATION_CREATE_UPDATE_DELETE')"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-soft-delete-stations"
          :disabled="isBulkMutating"
          @click="isBulkSoftDeleteOpen = true"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Chuyển vào thùng rác</span>
        </Button>
      </template>
      <template v-else>
        <Button
          v-if="hasPermission('STATION_CREATE_UPDATE_DELETE')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-restore-stations"
          :disabled="isBulkMutating"
          @click="handleBulkRestoreStations"
        >
          <RotateCcw class="w-3.5 h-3.5" />
          <span>Khôi phục</span>
        </Button>
        <Button
          v-if="isSuperAdmin"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-hard-delete-stations"
          :disabled="isBulkMutating"
          @click="isBulkHardDeleteOpen = true"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Xóa vĩnh viễn</span>
        </Button>
      </template>
    </BulkActionBar>

    <!-- Trash Tab Content -->
    <Card v-if="activeTab === 'TRASH'" class="border-border shadow-sm overflow-hidden">
      <CardHeader class="p-4 border-b border-border flex flex-row items-center justify-between gap-2">
        <div>
          <CardTitle class="text-sm font-bold text-foreground flex items-center gap-2">
            <Trash2 class="w-4 h-4 text-destructive" />
            <span>Thùng Rác Bến Xe ({{ trashedStations.length }})</span>
          </CardTitle>
          <p class="text-xs text-muted-foreground mt-0.5">
            Khôi phục bến xe đã xóa mềm hoặc xóa vĩnh viễn (chỉ Super Admin).
          </p>
        </div>
        <Button variant="ghost" size="sm" :disabled="trashedLoading" @click="fetchTrashedStations" class="h-8 text-xs">
          <RefreshCw class="w-3.5 h-3.5 mr-1" :class="{ 'animate-spin': trashedLoading }" /> Làm mới
        </Button>
      </CardHeader>

      <div v-if="trashedLoading" class="p-8 text-center text-xs text-muted-foreground">
        <Loader2 class="w-6 h-6 animate-spin mx-auto mb-2 text-primary" />
        Đang tải danh sách bến xe trong thùng rác...
      </div>

      <div v-else-if="trashedError" class="p-6 text-center text-xs text-destructive space-y-2">
        <AlertCircle class="w-6 h-6 mx-auto" />
        <p>{{ trashedError }}</p>
        <Button variant="outline" size="sm" @click="fetchTrashedStations" class="text-xs">Thử lại</Button>
      </div>

      <div v-else-if="trashedStations.length === 0" class="p-6">
        <EmptyState title="Thùng rác trống" description="Không có bến xe nào đã bị xóa mềm." />
      </div>

      <div v-else class="overflow-x-auto">
        <Table>
          <TableHeader>
            <TableRow class="bg-muted/40 hover:bg-muted/40">
              <TableHead class="w-10 py-2.5">
                <Checkbox
                  :checked="isAllCurrentSelected"
                  data-testid="select-all-trash-stations"
                  @update:checked="toggleSelectAllCurrent"
                />
              </TableHead>
              <TableHead class="text-xs font-semibold py-2.5">Mã Bến</TableHead>
              <TableHead class="text-xs font-semibold py-2.5">Tên Bến Xe</TableHead>
              <TableHead class="text-xs font-semibold py-2.5">Tỉnh / Thành</TableHead>
              <TableHead class="text-xs font-semibold py-2.5 text-right">Thao Tác</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            <TableRow v-for="s in trashedStations" :key="s.id" class="hover:bg-muted/30">
              <TableCell class="py-2.5">
                <Checkbox
                  :checked="selectedStationIds.includes(getStationNumericId(s))"
                  :data-testid="`select-trash-station-${getStationNumericId(s)}`"
                  @update:checked="(val) => toggleStationSelection(s, val)"
                />
              </TableCell>
              <TableCell class="font-bold text-primary tabular-nums text-xs">
                {{ s.code || s.id }}
              </TableCell>
              <TableCell class="font-semibold text-foreground text-xs">
                {{ s.name }}
              </TableCell>
              <TableCell class="text-muted-foreground text-xs">
                {{ s.province }}
              </TableCell>
              <TableCell class="text-right space-x-1 whitespace-nowrap text-xs">
                <Button
                  v-if="hasPermission('STATION_CREATE_UPDATE_DELETE')"
                  variant="outline"
                  size="sm"
                  class="h-7 px-2 text-xs gap-1"
                  :disabled="isBulkMutating"
                  :data-testid="`btn-restore-station-${getStationNumericId(s)}`"
                  @click="handleRestoreStation(s)"
                >
                  <RotateCcw class="w-3 h-3" />
                  <span>Khôi phục</span>
                </Button>
                <Button
                  v-if="isSuperAdmin"
                  variant="destructive"
                  size="sm"
                  class="h-7 px-2 text-xs gap-1"
                  :disabled="isBulkMutating"
                  :data-testid="`btn-hard-delete-station-${getStationNumericId(s)}`"
                  @click="hardDeleteTarget = s"
                >
                  <Trash2 class="w-3 h-3" />
                  <span>Xóa vĩnh viễn</span>
                </Button>
              </TableCell>
            </TableRow>
          </TableBody>
        </Table>
      </div>
    </Card>

    <!-- Stations Content -->
    <div v-else class="grid grid-cols-1 lg:grid-cols-3 gap-6">
      <!-- Form Create/Edit Station -->
      <Card class="border-border shadow-sm h-fit">
        <CardHeader class="pb-3 border-b border-border">
          <CardTitle class="text-sm font-bold flex items-center gap-2">
            <MapPin class="w-4 h-4 text-primary" />
            <span>{{ editingStationId ? 'Chỉnh Sửa Bến Xe' : 'Thêm Bến Xe Mới' }}</span>
          </CardTitle>
        </CardHeader>
        <CardContent class="p-4 space-y-3 text-xs">
          <div class="space-y-1">
            <label class="block font-semibold text-foreground">
              Mã Bến Xe (Code) <span class="text-destructive">*</span>
            </label>
            <Input
              v-model="newStation.id"
              data-testid="input-station-code"
              placeholder="VD: HN-GP, SG-MD..."
              class="h-9 text-xs uppercase tabular-nums"
              :disabled="!!editingStationId || isSubmittingStation"
            />
          </div>

          <div class="space-y-1">
            <label class="block font-semibold text-foreground">
              Tên Bến Xe <span class="text-destructive">*</span>
            </label>
            <Input
              v-model="newStation.name"
              data-testid="input-station-name"
              placeholder="VD: Bến xe Giáp Bát"
              :disabled="isSubmittingStation"
              class="h-9 text-xs"
            />
          </div>

          <div class="space-y-1">
            <label class="block font-semibold text-foreground">Tỉnh / Thành Phố</label>
            <Input
              v-model="newStation.province"
              data-testid="input-station-city"
              placeholder="VD: Hà Nội, TP. Hồ Chí Minh"
              :disabled="isSubmittingStation"
              class="h-9 text-xs"
            />
          </div>

          <div class="grid grid-cols-2 gap-2">
            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Vĩ độ (Lat)</label>
              <Input
                v-model="newStation.latitude"
                data-testid="input-station-lat"
                placeholder="10.8794"
                :disabled="isSubmittingStation"
                class="h-9 text-xs tabular-nums"
              />
            </div>
            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Kinh độ (Lng)</label>
              <Input
                v-model="newStation.longitude"
                data-testid="input-station-lng"
                placeholder="106.8141"
                :disabled="isSubmittingStation"
                class="h-9 text-xs tabular-nums"
              />
            </div>
          </div>

          <div class="pt-2 flex items-center gap-2">
            <Button
              v-if="editingStationId"
              variant="outline"
              size="sm"
              :disabled="isSubmittingStation"
              @click="cancelEditStation"
              class="text-xs flex-1"
            >
              Hủy
            </Button>
            <Button
              v-if="hasPermission('STATION_CREATE_UPDATE_DELETE')"
              size="sm"
              data-testid="save-station-btn"
              :disabled="isSubmittingStation"
              @click="handleAddOrUpdateStation"
              class="text-xs flex-1"
            >
              <Loader2 v-if="isSubmittingStation" class="w-3.5 h-3.5 mr-1 animate-spin" />
              <Plus v-else-if="!editingStationId" class="w-3.5 h-3.5 mr-1" />
              <Save v-else class="w-3.5 h-3.5 mr-1" />
              {{ editingStationId ? 'Cập Nhật' : 'Lưu Bến Xe' }}
            </Button>
          </div>
        </CardContent>
      </Card>

      <!-- Table Stations with Search, Filter & Pagination -->
      <div class="lg:col-span-2 space-y-4">
        <!-- Bản đồ Tổng quan & Chọn Tọa độ Bến xe (rộng rãi, dễ thao tác) -->
        <Card class="border-border shadow-sm overflow-hidden">
          <CardHeader class="px-4 py-3 border-b border-border flex flex-row items-center justify-between gap-2">
            <div>
              <CardTitle class="text-sm font-bold text-foreground">Bản Đồ Mạng Lưới Bến Xe Việt Nam</CardTitle>
              <p class="text-[11px] text-muted-foreground mt-0.5">
                Click vào bản đồ để lấy tọa độ GPS cho form bên trái, hoặc click vào ghim để sửa bến xe.
              </p>
            </div>
            <Badge variant="outline" class="text-[11px] tabular-nums shrink-0">
              {{ stations.filter(s => s.latitude != null && s.longitude != null).length }}/{{ stations.length }} có GPS
            </Badge>
          </CardHeader>
          <CardContent class="p-3">
            <StationPickerMap
              :stations="stations"
              :selected-lat="newStation.latitude"
              :selected-lng="newStation.longitude"
              :selected-name="newStation.name"
              height-class="h-72 sm:h-80"
              @pick="onMapPickCoords"
              @select-station="startEditStation"
            />
          </CardContent>
        </Card>

        <Card class="border-border shadow-sm overflow-hidden">
          <CardHeader class="p-4 border-b border-border space-y-3">
            <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
              <div>
                <CardTitle class="text-sm font-bold text-foreground flex items-center gap-2">
                  <span>Danh Mục Bến Xe Liên Tỉnh ({{ stations.length }})</span>
                  <Badge v-if="filteredStations.length !== stations.length" variant="secondary" class="text-[11px]">
                    Khớp {{ filteredStations.length }}
                  </Badge>
                </CardTitle>
                <p class="text-xs text-muted-foreground mt-0.5">
                  Quản lý danh sách các bến xe, trạm trung chuyển trong hệ sinh thái toàn quốc.
                </p>
              </div>
              <Button
                v-if="props.embedded"
                variant="ghost"
                size="sm"
                :disabled="stationsLoading"
                @click="fetchStations"
                class="h-8 text-xs shrink-0 self-start sm:self-auto"
              >
                <RefreshCw class="w-3.5 h-3.5 mr-1" :class="{ 'animate-spin': stationsLoading }" /> Làm mới
              </Button>
            </div>

            <!-- Search & Filter Controls -->
            <div v-if="stations.length > 0" class="grid grid-cols-1 sm:grid-cols-12 gap-2 pt-1">
              <!-- Search by name/code -->
              <div class="sm:col-span-6 relative">
                <Search class="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
                <Input
                  v-model="stationSearchQuery"
                  placeholder="Tìm theo tên bến, mã bến, tỉnh thành..."
                  class="h-8 text-xs pl-8 bg-background"
                  data-testid="input-station-search"
                />
                <button
                  v-if="stationSearchQuery"
                  @click="stationSearchQuery = ''"
                  class="absolute right-2.5 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground text-xs"
                  title="Xóa tìm kiếm"
                >
                  <X class="w-3 h-3" />
                </button>
              </div>

              <!-- Province Filter -->
              <div class="sm:col-span-4">
                <Select v-model="stationProvinceFilter">
                  <SelectTrigger class="h-8 text-xs" data-testid="select-station-province-filter">
                    <SelectValue placeholder="Tất cả tỉnh / thành" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="ALL">Tất cả tỉnh / thành ({{ uniqueStationProvinces.length }})</SelectItem>
                    <SelectItem v-for="prov in uniqueStationProvinces" :key="prov" :value="prov">
                      {{ prov }}
                    </SelectItem>
                  </SelectContent>
                </Select>
              </div>

              <!-- Status Filter -->
              <div class="sm:col-span-2">
                <Select v-model="stationStatusFilter">
                  <SelectTrigger class="h-8 text-xs" data-testid="select-station-status-filter">
                    <SelectValue placeholder="Trạng thái" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="ALL">Mọi trạng thái</SelectItem>
                    <SelectItem value="ACTIVE">Hoạt động</SelectItem>
                    <SelectItem value="INACTIVE">Tạm khóa</SelectItem>
                  </SelectContent>
                </Select>
              </div>
            </div>
          </CardHeader>

          <div v-if="stationsLoading" class="p-8 text-center text-xs text-muted-foreground">
            <Loader2 class="w-6 h-6 animate-spin mx-auto mb-2 text-primary" />
            Đang tải danh mục bến xe...
          </div>

          <div v-else-if="stationsError" class="p-6 text-center text-xs text-destructive space-y-2">
            <AlertCircle class="w-6 h-6 mx-auto" />
            <p>{{ stationsError }}</p>
            <Button variant="outline" size="sm" @click="fetchStations" class="text-xs">Thử lại</Button>
          </div>

          <div v-else-if="stations.length === 0" class="p-6">
            <EmptyState title="Chưa có bến xe nào" description="Nhập thông tin bên trái để tạo bến xe đầu tiên." />
          </div>

          <div v-else-if="filteredStations.length === 0" class="p-8 text-center text-xs text-muted-foreground space-y-2">
            <p>Không tìm thấy bến xe nào khớp với tiêu chí tìm kiếm.</p>
            <Button
              variant="outline"
              size="sm"
              @click="stationSearchQuery = ''; stationProvinceFilter = 'ALL'; stationStatusFilter = 'ALL'"
              class="text-xs"
            >
              Đặt lại bộ lọc
            </Button>
          </div>

          <div v-else class="overflow-x-auto">
            <Table>
              <TableHeader>
                <TableRow class="bg-muted/40 hover:bg-muted/40">
                  <TableHead class="w-10 py-2.5">
                    <Checkbox
                      :checked="isAllCurrentSelected"
                      data-testid="select-all-stations"
                      @update:checked="toggleSelectAllCurrent"
                    />
                  </TableHead>
                  <TableHead class="text-xs font-semibold py-2.5">Mã Bến</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5">Tên Bến Xe</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5">Tỉnh / Thành</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5 text-center">Trạng Thái</TableHead>
                  <TableHead class="text-xs font-semibold py-2.5 text-right">Thao Tác</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                <TableRow v-for="s in paginatedStations" :key="s.id" class="hover:bg-muted/30">
                  <TableCell class="py-2.5">
                    <Checkbox
                      :checked="selectedStationIds.includes(getStationNumericId(s))"
                      :data-testid="`select-station-${getStationNumericId(s)}`"
                      @update:checked="(val) => toggleStationSelection(s, val)"
                    />
                  </TableCell>
                  <TableCell class="font-bold text-primary tabular-nums text-xs">
                    {{ s.code || s.id }}
                  </TableCell>
                  <TableCell class="font-semibold text-foreground text-xs">
                    {{ s.name }}
                  </TableCell>
                  <TableCell class="text-muted-foreground text-xs">
                    {{ s.province }}
                  </TableCell>
                  <TableCell class="text-center text-xs">
                    <StatusBadge :status="s.status" />
                  </TableCell>
                  <TableCell class="text-right space-x-1 whitespace-nowrap text-xs">
                    <Button
                      v-if="hasPermission('STATION_CREATE_UPDATE_DELETE')"
                      variant="ghost"
                      size="sm"
                      @click="startEditStation(s)"
                      class="h-7 px-2 text-xs"
                    >
                      <Pencil class="w-3 h-3 text-muted-foreground" />
                    </Button>
                    <Button
                      v-if="hasPermission('STATION_CREATE_UPDATE_DELETE')"
                      variant="ghost"
                      size="sm"
                      @click="confirmDeleteStation(s)"
                      class="h-7 px-2 text-xs text-destructive hover:bg-destructive/10"
                    >
                      <Trash2 class="w-3 h-3" />
                    </Button>
                  </TableCell>
                </TableRow>
              </TableBody>
            </Table>
          </div>

          <!-- Station Pagination Toolbar -->
          <div
            v-if="filteredStations.length > 0"
            class="p-3 border-t border-border bg-muted/10 flex flex-col sm:flex-row items-center justify-between gap-2 text-xs text-muted-foreground"
            data-testid="stations-pagination"
          >
            <div class="flex items-center gap-2">
              <span>
                Hiển thị
                <strong class="text-foreground font-mono">
                  {{ (stationCurrentPage - 1) * stationPageSize + 1 }} - {{ Math.min(stationCurrentPage * stationPageSize, filteredStations.length) }}
                </strong>
                trên tổng số <strong class="text-foreground font-mono">{{ filteredStations.length }}</strong> bến xe
              </span>
              <div class="flex items-center gap-1.5 ml-2">
                <label for="station-page-size" class="text-xs">Mỗi trang:</label>
                <Select
                  :model-value="String(stationPageSize)"
                  @update:model-value="(val) => { stationPageSize = Number(val) }"
                >
                  <SelectTrigger id="station-page-size" class="h-7 w-16 px-2 text-xs">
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
                :disabled="stationCurrentPage <= 1"
                @click="stationCurrentPage--"
                data-testid="btn-station-prev-page"
              >
                <ChevronLeft class="w-3.5 h-3.5 mr-0.5" /> Trước
              </Button>

              <span class="px-2 font-mono font-semibold text-foreground text-xs">
                {{ stationCurrentPage }} / {{ stationTotalPages }}
              </span>

              <Button
                size="sm"
                variant="outline"
                class="h-7 text-xs"
                :disabled="stationCurrentPage >= stationTotalPages"
                @click="stationCurrentPage++"
                data-testid="btn-station-next-page"
              >
                Sau <ChevronRight class="w-3.5 h-3.5 ml-0.5" />
              </Button>
            </div>
          </div>
        </Card>
      </div>
    </div>

    <!-- Confirmation Dialog: Delete Station -->
    <AlertDialog :open="!!stationToDelete" @update:open="(val) => { if (!val) stationToDelete = null }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            Xác Nhận Xóa Bến Xe Liên Tỉnh
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-2">
            <p>
              Bạn có chắc chắn muốn xóa bến xe: <strong>{{ stationToDelete?.name }}</strong> (Mã: {{ stationToDelete?.code || stationToDelete?.id }})?
            </p>
            <p class="text-muted-foreground">
              Lưu ý: Bến xe đã có chuyến liên kết trong quá khứ hoặc hiện tại sẽ bị máy chủ từ chối xóa để bảo đảm toàn vẹn dữ liệu.
            </p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isSubmittingStation">Hủy bỏ</AlertDialogCancel>
          <AlertDialogAction
            :disabled="isSubmittingStation"
            class="bg-destructive text-destructive-foreground hover:bg-destructive/90 text-xs"
            @click="executeDeleteStation"
          >
            <Loader2 v-if="isSubmittingStation" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Xác Nhận Xóa
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Create Stations Dialog -->
    <Dialog v-model:open="isBulkCreateOpen">
      <DialogContent class="sm:max-w-3xl max-h-[85vh] flex flex-col">
        <DialogHeader>
          <DialogTitle class="text-base font-bold flex items-center gap-2">
            <ListPlus class="w-5 h-5 text-primary" />
            <span>Thêm Hàng Loạt Bến Xe</span>
          </DialogTitle>
          <DialogDescription class="text-xs">
            Nhập nhanh nhiều bến xe cùng lúc. Các dòng trống Mã hoặc Tên sẽ được bỏ qua.
          </DialogDescription>
        </DialogHeader>

        <div class="overflow-y-auto flex-1 space-y-2 py-2 pr-1">
          <div
            v-for="(row, idx) in bulkCreateRows"
            :key="idx"
            class="grid grid-cols-1 sm:grid-cols-12 gap-2 items-center p-2.5 rounded-lg border border-border bg-muted/20"
          >
            <div class="sm:col-span-2">
              <Input
                v-model="row.code"
                placeholder="Mã (VD: HN-MD)"
                class="h-8 text-xs uppercase tabular-nums"
                :data-testid="`bulk-station-code-${idx}`"
              />
            </div>
            <div class="sm:col-span-4">
              <Input
                v-model="row.name"
                placeholder="Tên bến xe *"
                class="h-8 text-xs"
                :data-testid="`bulk-station-name-${idx}`"
              />
            </div>
            <div class="sm:col-span-2">
              <Input
                v-model="row.city"
                placeholder="Tỉnh/Thành"
                class="h-8 text-xs"
                :data-testid="`bulk-station-city-${idx}`"
              />
            </div>
            <div class="sm:col-span-2">
              <Input
                v-model="row.latitude"
                placeholder="Vĩ độ"
                class="h-8 text-xs tabular-nums"
              />
            </div>
            <div class="sm:col-span-1">
              <Input
                v-model="row.longitude"
                placeholder="Kinh độ"
                class="h-8 text-xs tabular-nums"
              />
            </div>
            <div class="sm:col-span-1 flex justify-end">
              <Button
                type="button"
                variant="ghost"
                size="sm"
                class="h-8 w-8 p-0 text-destructive"
                :disabled="bulkCreateRows.length <= 1"
                @click="removeBulkCreateRow(idx)"
              >
                <X class="w-4 h-4" />
              </Button>
            </div>
          </div>

          <Button
            type="button"
            variant="outline"
            size="sm"
            class="h-8 text-xs gap-1"
            data-testid="btn-add-bulk-station-row"
            @click="addBulkCreateRow"
          >
            <Plus class="w-3.5 h-3.5" />
            <span>Thêm dòng</span>
          </Button>
        </div>

        <DialogFooter class="border-t border-border pt-3">
          <Button variant="outline" size="sm" class="text-xs" :disabled="isSubmittingBulkCreate" @click="isBulkCreateOpen = false">
            Hủy
          </Button>
          <Button
            size="sm"
            class="text-xs font-semibold"
            :disabled="isSubmittingBulkCreate"
            data-testid="btn-submit-bulk-stations"
            @click="handleBulkCreateStations"
          >
            <Loader2 v-if="isSubmittingBulkCreate" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Tạo Hàng Loạt ({{ bulkCreateRows.filter(r => r.code.trim() && r.name.trim()).length }})</span>
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- Bulk Soft Delete AlertDialog -->
    <AlertDialog :open="isBulkSoftDeleteOpen" @update:open="(val) => { if (!val) isBulkSoftDeleteOpen = false }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            Chuyển {{ selectedStationIds.length }} Bến Xe Vào Thùng Rác?
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs">
            Các bến xe được chọn sẽ bị xóa mềm và có thể khôi phục lại từ tab Thùng rác.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating">Hủy</AlertDialogCancel>
          <AlertDialogAction
            :disabled="isBulkMutating"
            class="bg-destructive text-destructive-foreground hover:bg-destructive/90 text-xs"
            @click="executeBulkSoftDelete"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Xác Nhận
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Single Hard Delete AlertDialog (Super Admin Only) -->
    <AlertDialog :open="!!hardDeleteTarget" @update:open="(val) => { if (!val) hardDeleteTarget = null }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            Xóa Vĩnh Viễn Bến Xe
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-1">
            <p>Bạn có chắc chắn muốn xóa vĩnh viễn bến xe <strong>{{ hardDeleteTarget?.name }}</strong>?</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating">Hủy</AlertDialogCancel>
          <AlertDialogAction
            :disabled="isBulkMutating"
            class="bg-destructive text-destructive-foreground hover:bg-destructive/90 text-xs"
            data-testid="confirm-hard-delete-station"
            @click="executeHardDeleteStation"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Xóa Vĩnh Viễn
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Hard Delete AlertDialog (Super Admin Only) -->
    <AlertDialog :open="isBulkHardDeleteOpen" @update:open="(val) => { if (!val) isBulkHardDeleteOpen = false }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            Xóa Vĩnh Viễn {{ selectedStationIds.length }} Bến Xe?
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-1">
            <p>Dữ liệu của các bến xe được chọn sẽ bị xóa hoàn toàn khỏi cơ sở dữ liệu.</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating">Hủy</AlertDialogCancel>
          <AlertDialogAction
            :disabled="isBulkMutating"
            class="bg-destructive text-destructive-foreground hover:bg-destructive/90 text-xs"
            data-testid="confirm-bulk-hard-delete-stations"
            @click="executeBulkHardDeleteStations"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Xóa Vĩnh Viễn
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Result Dialog -->
    <BulkResultDialog
      v-model:open="bulkResultOpen"
      :title="bulkResultTitle"
      :result="bulkResultData"
    />
  </div>
</template>
