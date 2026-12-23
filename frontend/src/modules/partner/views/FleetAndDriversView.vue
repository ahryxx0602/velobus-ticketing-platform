<script setup>
import { ref, computed, onMounted } from 'vue'
import { partnerApi } from '../api'
import { isOperatorNotFoundError } from '../composables/useOperatorProfileGuard'
import OperatorProfileMissingAlert from '../components/OperatorProfileMissingAlert.vue'
import { toast } from 'vue-sonner'

const missingOperatorProfile = ref(false)
import {
  Truck,
  Users,
  Plus,
  Wrench,
  CheckCircle,
  AlertTriangle,
  RefreshCw,
  Pencil,
  IdCard,
  Phone,
  Car,
  Layers,
  Trash2,
  RotateCcw,
  Archive,
  X
} from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Input } from '@/components/ui/input'
import { Checkbox } from '@/components/ui/checkbox'
import BulkActionBar from '@/shared/components/BulkActionBar.vue'
import BulkResultDialog from '@/shared/components/BulkResultDialog.vue'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle
} from '@/components/ui/alert-dialog'
import {
  Tabs,
  TabsList,
  TabsTrigger,
  TabsContent
} from '@/components/ui/tabs'

// Active tab
const activeTab = ref('VEHICLES')

// Loading & error states
const isLoadingVehicles = ref(false)
const isLoadingDrivers = ref(false)
const vehiclesError = ref('')
const driversError = ref('')

// Authoritative data lists
const vehicles = ref([])
const trashedVehicles = ref([])
const drivers = ref([])
const trashedDrivers = ref([])

// View mode toggles: ACTIVE vs TRASH
const vehicleViewMode = ref('ACTIVE')
const driverViewMode = ref('ACTIVE')

// Multi-select state
const selectedVehicleIds = ref([])
const selectedDriverIds = ref([])

// Bulk Result Dialog state
const isBulkResultOpen = ref(false)
const bulkResultTitle = ref('Kết quả xử lý hàng loạt')
const bulkResultData = ref(null)

function extractApiData(res) {
  return res?.data?.data !== undefined ? res.data.data : res?.data
}

function showBulkResult(title, res) {
  const data = extractApiData(res)
  if (data && typeof data === 'object') {
    bulkResultTitle.value = title
    bulkResultData.value = data
    isBulkResultOpen.value = true
  }
}

// ---------------------------------------------------------------------------
// VEHICLE DATA FETCHING & MUTATIONS
// ---------------------------------------------------------------------------
async function fetchVehicles() {
  isLoadingVehicles.value = true
  vehiclesError.value = ''
  try {
    const res = await partnerApi.getVehicles()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (!Array.isArray(data)) {
      throw new Error('Dữ liệu danh sách phương tiện từ máy chủ không hợp lệ (không phải danh sách)')
    }
    vehicles.value = data.filter(v => v && v.id != null)
    selectedVehicleIds.value = []
  } catch (err) {
    if (isOperatorNotFoundError(err)) {
      missingOperatorProfile.value = true
      vehiclesError.value = 'Tài khoản chưa có hồ sơ Nhà xe.'
      return
    }
    vehiclesError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách phương tiện'
    toast.error('Lỗi khi tải danh sách phương tiện: ' + vehiclesError.value)
  } finally {
    isLoadingVehicles.value = false
  }
}

async function fetchTrashedVehicles() {
  isLoadingVehicles.value = true
  vehiclesError.value = ''
  try {
    const res = await partnerApi.getTrashedVehicles()
    const data = extractApiData(res)
    if (!Array.isArray(data)) {
      throw new Error('Dữ liệu thùng rác phương tiện từ máy chủ không hợp lệ')
    }
    trashedVehicles.value = data.filter(v => v && v.id != null)
    selectedVehicleIds.value = []
  } catch (err) {
    if (isOperatorNotFoundError(err)) {
      missingOperatorProfile.value = true
      vehiclesError.value = 'Tài khoản chưa có hồ sơ Nhà xe.'
      return
    }
    vehiclesError.value = err?.response?.data?.message || err?.message || 'Không thể tải thùng rác phương tiện'
    toast.error('Lỗi khi tải thùng rác phương tiện: ' + vehiclesError.value)
  } finally {
    isLoadingVehicles.value = false
  }
}

function switchVehicleViewMode(mode) {
  if (vehicleViewMode.value === mode) return
  vehicleViewMode.value = mode
  selectedVehicleIds.value = []
  if (mode === 'TRASH') {
    fetchTrashedVehicles()
  } else {
    fetchVehicles()
  }
}

const currentVehiclesList = computed(() =>
  vehicleViewMode.value === 'TRASH' ? trashedVehicles.value : vehicles.value
)

const isAllVehiclesSelected = computed(() => {
  const list = currentVehiclesList.value
  return list.length > 0 && list.every(v => selectedVehicleIds.value.includes(v.id))
})

function toggleSelectAllVehicles(checked) {
  if (checked) {
    selectedVehicleIds.value = currentVehiclesList.value.map(v => v.id)
  } else {
    selectedVehicleIds.value = []
  }
}

function toggleVehicleSelection(id, checked) {
  if (checked) {
    if (!selectedVehicleIds.value.includes(id)) {
      selectedVehicleIds.value = [...selectedVehicleIds.value, id]
    }
  } else {
    selectedVehicleIds.value = selectedVehicleIds.value.filter(item => item !== id)
  }
}

const isBulkVehicleActionLoading = ref(false)

async function handleBulkSetVehicleStatus(maintenance) {
  if (selectedVehicleIds.value.length === 0 || isBulkVehicleActionLoading.value) return
  isBulkVehicleActionLoading.value = true
  try {
    const res = await partnerApi.bulkSetVehicleStatus(selectedVehicleIds.value, maintenance)
    showBulkResult(
      maintenance ? 'Kết quả chuyển bảo dưỡng hàng loạt' : 'Kết quả kích hoạt hàng loạt',
      res
    )
    await fetchVehicles()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi cập nhật trạng thái hàng loạt')
  } finally {
    isBulkVehicleActionLoading.value = false
  }
}

async function handleSoftDeleteVehicle(vehicle) {
  if (!vehicle?.id) return
  try {
    await partnerApi.deleteVehicle(vehicle.id)
    toast.success(`Đã chuyển xe ${vehicle.plateNumber} vào thùng rác`)
    await fetchVehicles()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể chuyển xe vào thùng rác')
  }
}

async function handleBulkSoftDeleteVehicles() {
  if (selectedVehicleIds.value.length === 0 || isBulkVehicleActionLoading.value) return
  isBulkVehicleActionLoading.value = true
  try {
    const res = await partnerApi.bulkSoftDeleteVehicles(selectedVehicleIds.value)
    showBulkResult('Kết quả chuyển phương tiện vào thùng rác', res)
    await fetchVehicles()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi chuyển phương tiện vào thùng rác')
  } finally {
    isBulkVehicleActionLoading.value = false
  }
}

async function handleRestoreVehicle(vehicle) {
  if (!vehicle?.id) return
  try {
    await partnerApi.restoreVehicle(vehicle.id)
    toast.success(`Đã khôi phục xe ${vehicle.plateNumber}`)
    await fetchTrashedVehicles()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể khôi phục phương tiện')
  }
}

async function handleBulkRestoreVehicles() {
  if (selectedVehicleIds.value.length === 0 || isBulkVehicleActionLoading.value) return
  isBulkVehicleActionLoading.value = true
  try {
    const res = await partnerApi.bulkRestoreVehicles(selectedVehicleIds.value)
    showBulkResult('Kết quả khôi phục phương tiện hàng loạt', res)
    await fetchTrashedVehicles()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi khôi phục phương tiện hàng loạt')
  } finally {
    isBulkVehicleActionLoading.value = false
  }
}

// Bulk Add Vehicles Modal
const isBulkVehicleModalOpen = ref(false)
const isSavingBulkVehicles = ref(false)
const bulkVehicleFormError = ref('')
const bulkVehicleRows = ref([])

function createEmptyBulkVehicleRow() {
  return {
    plateNumber: '',
    modelName: 'Xe Khách Tiêu Chuẩn',
    vehicleType: 'SLEEPER',
    seatRows: 9,
    seatsPerRow: 4,
    totalSeats: 36,
    vipRows: 2
  }
}

function openBulkAddVehicleModal() {
  bulkVehicleFormError.value = ''
  bulkVehicleRows.value = [createEmptyBulkVehicleRow(), createEmptyBulkVehicleRow()]
  isBulkVehicleModalOpen.value = true
}

function addBulkVehicleRow() {
  bulkVehicleRows.value.push(createEmptyBulkVehicleRow())
}

function removeBulkVehicleRow(idx) {
  if (bulkVehicleRows.value.length <= 1) return
  bulkVehicleRows.value.splice(idx, 1)
}

function updateBulkVehicleRowSeats(row) {
  const rows = Number(row.seatRows) || 0
  const cols = Number(row.seatsPerRow) || 0
  if (rows > 0 && cols > 0) {
    row.totalSeats = rows * cols
  }
}

async function handleBulkCreateVehicles() {
  bulkVehicleFormError.value = ''
  const plateRegex = /^[0-9]{2}[A-Z]-[0-9]{3,5}(\.[0-9]{2})?$/i
  const items = []

  for (let i = 0; i < bulkVehicleRows.value.length; i++) {
    const row = bulkVehicleRows.value[i]
    const rowNum = i + 1
    const plate = row.plateNumber?.trim()
    if (!plate || !plateRegex.test(plate)) {
      bulkVehicleFormError.value = `Dòng ${rowNum}: Biển số xe không hợp lệ (VD: 29B-123.45)`
      return
    }
    const model = row.modelName?.trim()
    if (!model) {
      bulkVehicleFormError.value = `Dòng ${rowNum}: Tên model xe không được để trống`
      return
    }
    const seatRows = Number(row.seatRows)
    const seatsPerRow = Number(row.seatsPerRow)
    const vipRows = Number(row.vipRows) || 0
    const totalSeats = Number(row.totalSeats)
    if (!seatRows || seatRows <= 0 || !seatsPerRow || seatsPerRow <= 0) {
      bulkVehicleFormError.value = `Dòng ${rowNum}: Số hàng ghế và ghế/hàng phải lớn hơn 0`
      return
    }
    if (vipRows < 0 || vipRows > seatRows) {
      bulkVehicleFormError.value = `Dòng ${rowNum}: Số hàng VIP không hợp lệ`
      return
    }
    if (!totalSeats || totalSeats <= 0 || totalSeats > 100) {
      bulkVehicleFormError.value = `Dòng ${rowNum}: Tổng số ghế phải từ 1 đến 100`
      return
    }
    items.push({
      plateNumber: plate.toUpperCase(),
      modelName: model,
      vehicleType: row.vehicleType,
      totalSeats,
      seatRows,
      seatsPerRow,
      vipRows
    })
  }

  isSavingBulkVehicles.value = true
  try {
    const res = await partnerApi.bulkCreateVehicles(items)
    isBulkVehicleModalOpen.value = false
    showBulkResult('Kết quả thêm nhiều phương tiện', res)
    await fetchVehicles()
  } catch (err) {
    bulkVehicleFormError.value = err?.response?.data?.message || err?.message || 'Lỗi khi thêm nhiều phương tiện'
    toast.error(bulkVehicleFormError.value)
  } finally {
    isSavingBulkVehicles.value = false
  }
}

// Vehicle Modal Form State
const isVehicleModalOpen = ref(false)
const isEditingVehicle = ref(false)
const editingVehicleId = ref(null)
const isSavingVehicle = ref(false)
const vehicleFormError = ref('')

const vehicleForm = ref({
  plateNumber: '',
  modelName: 'Xe Khách Tiêu Chuẩn',
  vehicleType: 'SLEEPER',
  totalSeats: 36,
  seatRows: 9,
  seatsPerRow: 4,
  vipRows: 2
})

function resetVehicleForm() {
  vehicleForm.value = {
    plateNumber: '',
    modelName: 'Xe Khách Tiêu Chuẩn',
    vehicleType: 'SLEEPER',
    totalSeats: 36,
    seatRows: 9,
    seatsPerRow: 4,
    vipRows: 2
  }
  vehicleFormError.value = ''
  editingVehicleId.value = null
  isEditingVehicle.value = false
}

function openAddVehicleModal() {
  resetVehicleForm()
  isEditingVehicle.value = false
  isVehicleModalOpen.value = true
}

function openEditVehicleModal(vehicle) {
  if (!vehicle || vehicle.id == null) {
    toast.error('Thông tin phương tiện không hợp lệ.')
    return
  }
  resetVehicleForm()
  isEditingVehicle.value = true
  editingVehicleId.value = vehicle.id
  vehicleForm.value = {
    plateNumber: vehicle.plateNumber || '',
    modelName: vehicle.modelName || '',
    vehicleType: vehicle.vehicleType || 'SLEEPER',
    totalSeats: Number(vehicle.totalSeats) > 0 ? Number(vehicle.totalSeats) : 0,
    seatRows: Number(vehicle.seatRows) > 0 ? Number(vehicle.seatRows) : 0,
    seatsPerRow: Number(vehicle.seatsPerRow) > 0 ? Number(vehicle.seatsPerRow) : 0,
    vipRows: Number(vehicle.vipRows) >= 0 ? Number(vehicle.vipRows) : 0
  }
  isVehicleModalOpen.value = true
}

// Auto recalculate total seats when rows change
function updateSeatCalculation() {
  const rows = Number(vehicleForm.value.seatRows) || 0
  const cols = Number(vehicleForm.value.seatsPerRow) || 0
  if (rows > 0 && cols > 0) {
    vehicleForm.value.totalSeats = rows * cols
  }
}

async function handleSaveVehicle() {
  vehicleFormError.value = ''

  const plate = vehicleForm.value.plateNumber?.trim()
  if (!plate) {
    vehicleFormError.value = 'Biển số xe không được để trống'
    return
  }

  const plateRegex = /^[0-9]{2}[A-Z]-[0-9]{3,5}(\.[0-9]{2})?$/i
  if (!plateRegex.test(plate)) {
    vehicleFormError.value = 'Biển số xe không đúng định dạng chuẩn Bộ GTVT (VD: 29B-123.45)'
    return
  }

  const model = vehicleForm.value.modelName?.trim()
  if (!model) {
    vehicleFormError.value = 'Tên model xe không được để trống'
    return
  }

  if (!vehicleForm.value.seatRows || vehicleForm.value.seatRows <= 0) {
    vehicleFormError.value = 'Số hàng ghế phải lớn hơn 0'
    return
  }
  if (!vehicleForm.value.seatsPerRow || vehicleForm.value.seatsPerRow <= 0) {
    vehicleFormError.value = 'Số ghế mỗi hàng phải lớn hơn 0'
    return
  }
  if (vehicleForm.value.vipRows < 0 || vehicleForm.value.vipRows > vehicleForm.value.seatRows) {
    vehicleFormError.value = 'Số hàng ghế VIP không hợp lệ (không vượt quá tổng hàng ghế)'
    return
  }

  const calculatedSeats = Number(vehicleForm.value.totalSeats)
  if (!calculatedSeats || calculatedSeats <= 0 || calculatedSeats > 100) {
    vehicleFormError.value = 'Tổng số ghế xe phải từ 1 đến 100 theo tiêu chuẩn đăng kiểm'
    return
  }

  const payload = {
    plateNumber: plate.toUpperCase(),
    modelName: model,
    vehicleType: vehicleForm.value.vehicleType,
    totalSeats: Number(vehicleForm.value.totalSeats),
    seatRows: Number(vehicleForm.value.seatRows),
    seatsPerRow: Number(vehicleForm.value.seatsPerRow),
    vipRows: Number(vehicleForm.value.vipRows) || 0
  }

  isSavingVehicle.value = true
  try {
    if (isEditingVehicle.value && editingVehicleId.value) {
      await partnerApi.updateVehicle(editingVehicleId.value, payload)
      toast.success(`Cập nhật xe ${payload.plateNumber} thành công`)
    } else {
      await partnerApi.createVehicle(payload)
      toast.success(`Thêm mới xe ${payload.plateNumber} thành công`)
    }
    isVehicleModalOpen.value = false
    await fetchVehicles()
  } catch (err) {
    vehicleFormError.value = err?.response?.data?.message || err?.message || 'Lỗi khi lưu thông tin phương tiện'
    toast.error(vehicleFormError.value)
  } finally {
    isSavingVehicle.value = false
  }
}

// Vehicle Status Maintenance / Activate Modal
const isStatusConfirmOpen = ref(false)
const selectedVehicleForStatus = ref(null)
const isUpdatingStatus = ref(false)

function openStatusConfirm(vehicle) {
  selectedVehicleForStatus.value = vehicle
  isStatusConfirmOpen.value = true
}

async function handleToggleVehicleStatus() {
  if (!selectedVehicleForStatus.value) return
  const vehicle = selectedVehicleForStatus.value
  const isMaintenance = vehicle.status === 'MAINTENANCE'

  isUpdatingStatus.value = true
  try {
    if (isMaintenance) {
      await partnerApi.activateVehicle(vehicle.id)
      toast.success(`Đã kích hoạt xe ${vehicle.plateNumber} vào hoạt động`)
    } else {
      await partnerApi.setVehicleMaintenance(vehicle.id)
      toast.success(`Đã chuyển xe ${vehicle.plateNumber} sang trạng thái bảo dưỡng`)
    }
    isStatusConfirmOpen.value = false
    selectedVehicleForStatus.value = null
    await fetchVehicles()
  } catch (err) {
    toast.error('Lỗi khi cập nhật trạng thái xe: ' + (err?.response?.data?.message || err?.message))
  } finally {
    isUpdatingStatus.value = false
  }
}

// ---------------------------------------------------------------------------
// DRIVER DATA FETCHING & MUTATIONS
// ---------------------------------------------------------------------------
async function fetchDrivers() {
  isLoadingDrivers.value = true
  driversError.value = ''
  try {
    const res = await partnerApi.getDrivers()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (!Array.isArray(data)) {
      throw new Error('Dữ liệu danh sách tài xế từ máy chủ không hợp lệ (không phải danh sách)')
    }
    drivers.value = data.filter(d => d && d.id != null)
    selectedDriverIds.value = []
  } catch (err) {
    if (isOperatorNotFoundError(err)) {
      missingOperatorProfile.value = true
      driversError.value = 'Tài khoản chưa có hồ sơ Nhà xe.'
      return
    }
    driversError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách tài xế'
    toast.error('Lỗi khi tải danh sách tài xế: ' + driversError.value)
  } finally {
    isLoadingDrivers.value = false
  }
}

async function fetchTrashedDrivers() {
  isLoadingDrivers.value = true
  driversError.value = ''
  try {
    const res = await partnerApi.getTrashedDrivers()
    const data = extractApiData(res)
    if (!Array.isArray(data)) {
      throw new Error('Dữ liệu thùng rác tài xế từ máy chủ không hợp lệ')
    }
    trashedDrivers.value = data.filter(d => d && d.id != null)
    selectedDriverIds.value = []
  } catch (err) {
    if (isOperatorNotFoundError(err)) {
      missingOperatorProfile.value = true
      driversError.value = 'Tài khoản chưa có hồ sơ Nhà xe.'
      return
    }
    driversError.value = err?.response?.data?.message || err?.message || 'Không thể tải thùng rác tài xế'
    toast.error('Lỗi khi tải thùng rác tài xế: ' + driversError.value)
  } finally {
    isLoadingDrivers.value = false
  }
}

function switchDriverViewMode(mode) {
  if (driverViewMode.value === mode) return
  driverViewMode.value = mode
  selectedDriverIds.value = []
  if (mode === 'TRASH') {
    fetchTrashedDrivers()
  } else {
    fetchDrivers()
  }
}

const currentDriversList = computed(() =>
  driverViewMode.value === 'TRASH' ? trashedDrivers.value : drivers.value
)

const isAllDriversSelected = computed(() => {
  const list = currentDriversList.value
  return list.length > 0 && list.every(d => selectedDriverIds.value.includes(d.id))
})

function toggleSelectAllDrivers(checked) {
  if (checked) {
    selectedDriverIds.value = currentDriversList.value.map(d => d.id)
  } else {
    selectedDriverIds.value = []
  }
}

function toggleDriverSelection(id, checked) {
  if (checked) {
    if (!selectedDriverIds.value.includes(id)) {
      selectedDriverIds.value = [...selectedDriverIds.value, id]
    }
  } else {
    selectedDriverIds.value = selectedDriverIds.value.filter(item => item !== id)
  }
}

const isBulkDriverActionLoading = ref(false)

async function handleSoftDeleteDriver(driver) {
  if (!driver?.id) return
  try {
    await partnerApi.deleteDriver(driver.id)
    toast.success(`Đã chuyển tài xế ${driver.fullName} vào thùng rác`)
    await fetchDrivers()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể chuyển tài xế vào thùng rác')
  }
}

async function handleBulkSoftDeleteDrivers() {
  if (selectedDriverIds.value.length === 0 || isBulkDriverActionLoading.value) return
  isBulkDriverActionLoading.value = true
  try {
    const res = await partnerApi.bulkSoftDeleteDrivers(selectedDriverIds.value)
    showBulkResult('Kết quả chuyển tài xế vào thùng rác', res)
    await fetchDrivers()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi chuyển tài xế vào thùng rác')
  } finally {
    isBulkDriverActionLoading.value = false
  }
}

async function handleRestoreDriver(driver) {
  if (!driver?.id) return
  try {
    await partnerApi.restoreDriver(driver.id)
    toast.success(`Đã khôi phục tài xế ${driver.fullName}`)
    await fetchTrashedDrivers()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể khôi phục tài xế')
  }
}

async function handleBulkRestoreDrivers() {
  if (selectedDriverIds.value.length === 0 || isBulkDriverActionLoading.value) return
  isBulkDriverActionLoading.value = true
  try {
    const res = await partnerApi.bulkRestoreDrivers(selectedDriverIds.value)
    showBulkResult('Kết quả khôi phục tài xế hàng loạt', res)
    await fetchTrashedDrivers()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi khôi phục tài xế hàng loạt')
  } finally {
    isBulkDriverActionLoading.value = false
  }
}

// Bulk Add Drivers Modal
const isBulkDriverModalOpen = ref(false)
const isSavingBulkDrivers = ref(false)
const bulkDriverFormError = ref('')
const bulkDriverRows = ref([])

function createEmptyBulkDriverRow() {
  return {
    fullName: '',
    phone: '',
    licenseNumber: ''
  }
}

function openBulkAddDriverModal() {
  bulkDriverFormError.value = ''
  bulkDriverRows.value = [createEmptyBulkDriverRow(), createEmptyBulkDriverRow()]
  isBulkDriverModalOpen.value = true
}

function addBulkDriverRow() {
  bulkDriverRows.value.push(createEmptyBulkDriverRow())
}

function removeBulkDriverRow(idx) {
  if (bulkDriverRows.value.length <= 1) return
  bulkDriverRows.value.splice(idx, 1)
}

async function handleBulkCreateDrivers() {
  bulkDriverFormError.value = ''
  const phoneRegex = /(84|0[3|5|7|8|9])+([0-9]{8})\b/
  const items = []

  for (let i = 0; i < bulkDriverRows.value.length; i++) {
    const row = bulkDriverRows.value[i]
    const rowNum = i + 1
    const fullName = row.fullName?.trim()
    if (!fullName) {
      bulkDriverFormError.value = `Dòng ${rowNum}: Họ và tên tài xế không được để trống`
      return
    }
    const phone = row.phone?.trim()
    if (!phone || !phoneRegex.test(phone)) {
      bulkDriverFormError.value = `Dòng ${rowNum}: Số điện thoại không hợp lệ (10 số VN)`
      return
    }
    const licenseNumber = row.licenseNumber?.trim()
    if (!licenseNumber) {
      bulkDriverFormError.value = `Dòng ${rowNum}: Số GPLX không được để trống`
      return
    }
    items.push({ fullName, phone, licenseNumber })
  }

  isSavingBulkDrivers.value = true
  try {
    const res = await partnerApi.bulkCreateDrivers(items)
    isBulkDriverModalOpen.value = false
    showBulkResult('Kết quả thêm nhiều tài xế', res)
    await fetchDrivers()
  } catch (err) {
    bulkDriverFormError.value = err?.response?.data?.message || err?.message || 'Lỗi khi thêm nhiều tài xế'
    toast.error(bulkDriverFormError.value)
  } finally {
    isSavingBulkDrivers.value = false
  }
}

// Driver Modal Form State
const isDriverModalOpen = ref(false)
const isEditingDriver = ref(false)
const editingDriverId = ref(null)
const isSavingDriver = ref(false)
const driverFormError = ref('')

const driverForm = ref({
  fullName: '',
  phone: '',
  licenseNumber: ''
})

function resetDriverForm() {
  driverForm.value = {
    fullName: '',
    phone: '',
    licenseNumber: ''
  }
  driverFormError.value = ''
  editingDriverId.value = null
  isEditingDriver.value = false
}

function openAddDriverModal() {
  resetDriverForm()
  isEditingDriver.value = false
  isDriverModalOpen.value = true
}

function openEditDriverModal(driver) {
  resetDriverForm()
  isEditingDriver.value = true
  editingDriverId.value = driver.id
  driverForm.value = {
    fullName: driver.fullName || '',
    phone: driver.phone || '',
    licenseNumber: driver.licenseNumber || ''
  }
  isDriverModalOpen.value = true
}

async function handleSaveDriver() {
  driverFormError.value = ''

  const name = driverForm.value.fullName?.trim()
  if (!name) {
    driverFormError.value = 'Họ và tên tài xế không được để trống'
    return
  }

  const phone = driverForm.value.phone?.trim()
  const phoneRegex = /(84|0[3|5|7|8|9])+([0-9]{8})\b/
  if (!phone || !phoneRegex.test(phone)) {
    driverFormError.value = 'Số điện thoại không hợp lệ (định dạng 10 số VN)'
    return
  }

  const license = driverForm.value.licenseNumber?.trim()
  if (!license) {
    driverFormError.value = 'Số giấy phép lái xe không được để trống'
    return
  }

  const payload = {
    fullName: name,
    phone: phone,
    licenseNumber: license
  }

  isSavingDriver.value = true
  try {
    if (isEditingDriver.value && editingDriverId.value) {
      await partnerApi.updateDriver(editingDriverId.value, payload)
      toast.success(`Cập nhật tài xế ${payload.fullName} thành công`)
    } else {
      await partnerApi.createDriver(payload)
      toast.success(`Thêm mới tài xế ${payload.fullName} thành công`)
    }
    isDriverModalOpen.value = false
    await fetchDrivers()
  } catch (err) {
    driverFormError.value = err?.response?.data?.message || err?.message || 'Lỗi khi lưu thông tin tài xế'
    toast.error(driverFormError.value)
  } finally {
    isSavingDriver.value = false
  }
}

function formatVehicleTypeName(type) {
  switch (type) {
    case 'SLEEPER': return 'Giường nằm cao cấp'
    case 'LIMOUSINE': return 'Limousine VIP'
    case 'SEAT': return 'Ghế ngồi tiêu chuẩn'
    default: return type || 'Khác'
  }
}

onMounted(() => {
  fetchVehicles()
  fetchDrivers()
})
</script>

<template>
  <div class="space-y-6">
    <OperatorProfileMissingAlert v-if="missingOperatorProfile" />
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4 pb-2 border-b border-border">
      <div>
        <h1 class="text-2xl sm:text-[28px] font-extrabold tracking-[-0.03em] text-foreground flex items-center gap-2">
          <Truck class="w-6 h-6 text-primary" />
          <span>Quản Trị Đội Xe & Danh Sách Tài Xế</span>
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Hồ sơ phương tiện vận tải và đội ngũ tài xế được ủy quyền vận hành theo quy chuẩn Bộ Giao Thông Vận Tải.
        </p>
      </div>

      <div class="flex items-center gap-2">
        <template v-if="activeTab === 'VEHICLES'">
          <Button
            v-if="vehicleViewMode === 'ACTIVE'"
            variant="outline"
            size="sm"
            data-testid="btn-bulk-add-vehicles"
            class="text-xs font-semibold"
            @click="openBulkAddVehicleModal"
          >
            <Layers class="w-3.5 h-3.5 mr-1" /> Thêm nhiều xe
          </Button>
          <Button
            size="sm"
            data-testid="btn-add-vehicle"
            class="bg-primary hover:bg-primary/90 text-primary-foreground text-xs font-semibold"
            @click="openAddVehicleModal"
          >
            <Plus class="w-3.5 h-3.5 mr-1" /> Thêm Phương Tiện
          </Button>
        </template>

        <template v-else>
          <Button
            v-if="driverViewMode === 'ACTIVE'"
            variant="outline"
            size="sm"
            data-testid="btn-bulk-add-drivers"
            class="text-xs font-semibold"
            @click="openBulkAddDriverModal"
          >
            <Layers class="w-3.5 h-3.5 mr-1" /> Thêm nhiều tài xế
          </Button>
          <Button
            size="sm"
            data-testid="btn-add-driver"
            class="bg-primary hover:bg-primary/90 text-primary-foreground text-xs font-semibold"
            @click="openAddDriverModal"
          >
            <Plus class="w-3.5 h-3.5 mr-1" /> Thêm Tài Xế
          </Button>
        </template>
      </div>
    </div>

    <!-- Tabs Container -->
    <Tabs v-model="activeTab" class="w-full space-y-4">
      <div class="flex items-center justify-between">
        <TabsList class="grid w-full max-w-[360px] grid-cols-2">
          <TabsTrigger value="VEHICLES" data-testid="tab-vehicles" class="text-xs">
            <Car class="w-3.5 h-3.5 mr-1.5" />
            Phương Tiện ({{ vehicles.length }})
          </TabsTrigger>
          <TabsTrigger value="DRIVERS" data-testid="tab-drivers" class="text-xs">
            <Users class="w-3.5 h-3.5 mr-1.5" />
            Tài Xế ({{ drivers.length }})
          </TabsTrigger>
        </TabsList>

        <Button
          variant="outline"
          size="sm"
          class="h-8 text-xs"
          @click="activeTab === 'VEHICLES' ? (vehicleViewMode === 'TRASH' ? fetchTrashedVehicles() : fetchVehicles()) : (driverViewMode === 'TRASH' ? fetchTrashedDrivers() : fetchDrivers())"
        >
          <RefreshCw class="w-3.5 h-3.5 mr-1" /> Làm mới
        </Button>
      </div>

      <!-- TAB 1: VEHICLES -->
      <TabsContent value="VEHICLES" class="space-y-4 m-0">
        <!-- Active vs Trash Toggle -->
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="inline-flex items-center rounded-lg border border-border bg-muted/40 p-1">
            <Button
              type="button"
              size="sm"
              :variant="vehicleViewMode === 'ACTIVE' ? 'default' : 'ghost'"
              class="h-7 px-3 text-xs"
              data-testid="vehicles-view-active"
              @click="switchVehicleViewMode('ACTIVE')"
            >
              Đang hoạt động
            </Button>
            <Button
              type="button"
              size="sm"
              :variant="vehicleViewMode === 'TRASH' ? 'default' : 'ghost'"
              class="h-7 px-3 text-xs gap-1.5"
              data-testid="vehicles-view-trash"
              @click="switchVehicleViewMode('TRASH')"
            >
              <Archive class="w-3.5 h-3.5" />
              <span>Thùng rác</span>
            </Button>
          </div>
        </div>

        <!-- Bulk Action Bar for Vehicles -->
        <BulkActionBar
          :selected-count="selectedVehicleIds.length"
          item-label="phương tiện"
          @clear="selectedVehicleIds = []"
        >
          <template v-if="vehicleViewMode === 'ACTIVE'">
            <Button
              size="sm"
              variant="outline"
              class="h-7 text-xs gap-1"
              :disabled="isBulkVehicleActionLoading"
              data-testid="btn-bulk-vehicles-maintenance"
              @click="handleBulkSetVehicleStatus(true)"
            >
              <Wrench class="w-3.5 h-3.5" /> Bảo dưỡng hàng loạt
            </Button>
            <Button
              size="sm"
              variant="outline"
              class="h-7 text-xs gap-1"
              :disabled="isBulkVehicleActionLoading"
              data-testid="btn-bulk-vehicles-activate"
              @click="handleBulkSetVehicleStatus(false)"
            >
              <CheckCircle class="w-3.5 h-3.5" /> Kích hoạt hàng loạt
            </Button>
            <Button
              size="sm"
              variant="destructive"
              class="h-7 text-xs gap-1"
              :disabled="isBulkVehicleActionLoading"
              data-testid="btn-bulk-vehicles-soft-delete"
              @click="handleBulkSoftDeleteVehicles"
            >
              <Trash2 class="w-3.5 h-3.5" /> Chuyển vào thùng rác
            </Button>
          </template>
          <template v-else>
            <Button
              size="sm"
              variant="default"
              class="h-7 text-xs gap-1"
              :disabled="isBulkVehicleActionLoading"
              data-testid="btn-bulk-vehicles-restore"
              @click="handleBulkRestoreVehicles"
            >
              <RotateCcw class="w-3.5 h-3.5" /> Khôi phục hàng loạt
            </Button>
          </template>
        </BulkActionBar>

        <div v-if="isLoadingVehicles" class="p-8 text-center text-xs text-muted-foreground">
          <RefreshCw class="w-5 h-5 mx-auto animate-spin mb-2 text-primary" />
          Đang tải dữ liệu đội xe từ máy chủ...
        </div>

        <div v-else-if="vehiclesError" class="p-6 bg-destructive/10 border border-destructive/20 rounded-lg text-xs text-destructive flex items-center justify-between">
          <div class="flex items-center gap-2">
            <AlertTriangle class="w-4 h-4" />
            <span>{{ vehiclesError }}</span>
          </div>
          <Button variant="outline" size="sm" @click="vehicleViewMode === 'TRASH' ? fetchTrashedVehicles() : fetchVehicles()" class="text-xs">Thử lại</Button>
        </div>

        <div v-else-if="currentVehiclesList.length === 0" class="p-12 text-center border border-dashed rounded-xl bg-muted/20">
          <Car class="w-10 h-10 mx-auto text-muted-foreground/50 mb-2" />
          <h3 class="text-sm font-semibold text-foreground">
            {{ vehicleViewMode === 'TRASH' ? 'Thùng rác phương tiện trống' : 'Chưa có phương tiện nào' }}
          </h3>
          <p class="text-xs text-muted-foreground mt-1 max-w-sm mx-auto">
            {{ vehicleViewMode === 'TRASH'
              ? 'Không có phương tiện nào trong thùng rác.'
              : 'Nhà xe chưa đăng ký xe nào vào đội xe. Hãy thêm xe đầu tiên để bắt đầu lập lịch trình.' }}
          </p>
          <Button v-if="vehicleViewMode === 'ACTIVE'" size="sm" class="mt-4 text-xs" @click="openAddVehicleModal">
            <Plus class="w-3.5 h-3.5 mr-1" /> Thêm Phương Tiện Đầu Tiên
          </Button>
        </div>

        <div v-else class="rounded-2xl border border-border bg-card shadow-sm overflow-hidden">
          <div class="overflow-x-auto">
            <table class="w-full text-left border-collapse text-xs">
              <thead>
                <tr class="bg-muted/40 border-b border-border text-muted-foreground uppercase tracking-wider text-[12px]">
                  <th class="py-3 px-4 w-10">
                    <Checkbox
                      :model-value="isAllVehiclesSelected"
                      aria-label="Chọn tất cả phương tiện"
                      @update:model-value="toggleSelectAllVehicles"
                    />
                  </th>
                  <th class="py-3 px-4 font-semibold">Biển Số Xe</th>
                  <th class="py-3 px-4 font-semibold">Dòng Xe / Model</th>
                  <th class="py-3 px-4 font-semibold">Phân Loại</th>
                  <th class="py-3 px-4 font-semibold text-center">Cấu Hình Ghế</th>
                  <th class="py-3 px-4 font-semibold text-center">Hàng VIP</th>
                  <th class="py-3 px-4 font-semibold text-center">Trạng Thái</th>
                  <th class="py-3 px-4 font-semibold text-right">Thao Tác</th>
                </tr>
              </thead>
              <tbody class="divide-y divide-border">
                <tr v-for="v in currentVehiclesList" :key="v.id" class="hover:bg-muted/30 transition-colors">
                  <td class="py-3.5 px-4">
                    <Checkbox
                      :model-value="selectedVehicleIds.includes(v.id)"
                      :aria-label="`Chọn xe ${v.plateNumber}`"
                      @update:model-value="val => toggleVehicleSelection(v.id, val)"
                    />
                  </td>
                  <td class="py-3.5 px-4 font-mono font-bold text-primary text-sm">{{ v.plateNumber }}</td>
                  <td class="py-3.5 px-4 font-medium text-foreground">{{ v.modelName || 'Chưa cập nhật' }}</td>
                  <td class="py-3.5 px-4 text-muted-foreground">
                    <Badge variant="outline" class="text-[12px] font-normal">
                      {{ formatVehicleTypeName(v.vehicleType) }}
                    </Badge>
                  </td>
                  <td class="py-3.5 px-4 text-center">
                    <span class="font-bold tabular-nums text-foreground">{{ v.totalSeats }}</span> chỗ
                    <span class="text-[12px] text-muted-foreground">({{ v.seatRows }}x{{ v.seatsPerRow }})</span>
                  </td>
                  <td class="py-3.5 px-4 text-center">
                    <Badge v-if="v.vipRows > 0" variant="secondary" class="text-[11px] bg-status-warning-bg text-status-warning border-status-warning/25">
                      {{ v.vipRows }} hàng
                    </Badge>
                    <span v-else class="text-muted-foreground text-[12px]">0</span>
                  </td>
                  <td class="py-3.5 px-4 text-center">
                    <Badge
                      :variant="v.status === 'ACTIVE' ? 'default' : 'outline'"
                      :class="v.status === 'ACTIVE' ? 'bg-status-success-bg text-status-success hover:bg-status-success-bg border-status-success/25' : 'bg-status-warning-bg text-status-warning hover:bg-status-warning-bg border-status-warning/25'"
                      class="text-[11px] font-semibold"
                    >
                      {{ v.status === 'ACTIVE' ? 'Sẵn Sàng Chạy' : 'Bảo Dưỡng' }}
                    </Badge>
                  </td>
                  <td class="py-3.5 px-4 text-right">
                    <div v-if="vehicleViewMode === 'ACTIVE'" class="flex items-center justify-end gap-1.5">
                      <Button
                        variant="ghost"
                        size="sm"
                        class="h-7 px-2 text-xs"
                        @click="openEditVehicleModal(v)"
                        title="Chỉnh sửa thông số xe"
                      >
                        <Pencil class="w-3.5 h-3.5 mr-1" /> Sửa
                      </Button>
                      <Button
                        variant="outline"
                        size="sm"
                        class="h-7 px-2 text-xs"
                        :class="v.status === 'ACTIVE' ? 'text-status-warning border-status-warning/25 hover:bg-muted' : 'text-status-success border-status-success/25 hover:bg-muted'"
                        @click="openStatusConfirm(v)"
                      >
                        <Wrench v-if="v.status === 'ACTIVE'" class="w-3.5 h-3.5 mr-1" />
                        <CheckCircle v-else class="w-3.5 h-3.5 mr-1" />
                        {{ v.status === 'ACTIVE' ? 'Bảo Dưỡng' : 'Kích Hoạt' }}
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        class="h-7 px-2 text-xs text-destructive hover:text-destructive hover:bg-destructive/10"
                        title="Chuyển vào thùng rác"
                        @click="handleSoftDeleteVehicle(v)"
                      >
                        <Trash2 class="w-3.5 h-3.5 mr-1" /> Xóa tạm
                      </Button>
                    </div>
                    <div v-else class="flex items-center justify-end gap-1.5">
                      <Button
                        variant="outline"
                        size="sm"
                        class="h-7 px-2 text-xs text-primary border-primary/30 hover:bg-primary/10"
                        @click="handleRestoreVehicle(v)"
                      >
                        <RotateCcw class="w-3.5 h-3.5 mr-1" /> Khôi phục
                      </Button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </TabsContent>

      <!-- TAB 2: DRIVERS -->
      <TabsContent value="DRIVERS" class="space-y-4 m-0">
        <!-- Active vs Trash Toggle -->
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="inline-flex items-center rounded-lg border border-border bg-muted/40 p-1">
            <Button
              type="button"
              size="sm"
              :variant="driverViewMode === 'ACTIVE' ? 'default' : 'ghost'"
              class="h-7 px-3 text-xs"
              data-testid="drivers-view-active"
              @click="switchDriverViewMode('ACTIVE')"
            >
              Đang hoạt động
            </Button>
            <Button
              type="button"
              size="sm"
              :variant="driverViewMode === 'TRASH' ? 'default' : 'ghost'"
              class="h-7 px-3 text-xs gap-1.5"
              data-testid="drivers-view-trash"
              @click="switchDriverViewMode('TRASH')"
            >
              <Archive class="w-3.5 h-3.5" />
              <span>Thùng rác</span>
            </Button>
          </div>
        </div>

        <!-- Bulk Action Bar for Drivers -->
        <BulkActionBar
          :selected-count="selectedDriverIds.length"
          item-label="tài xế"
          @clear="selectedDriverIds = []"
        >
          <template v-if="driverViewMode === 'ACTIVE'">
            <Button
              size="sm"
              variant="destructive"
              class="h-7 text-xs gap-1"
              :disabled="isBulkDriverActionLoading"
              data-testid="btn-bulk-drivers-soft-delete"
              @click="handleBulkSoftDeleteDrivers"
            >
              <Trash2 class="w-3.5 h-3.5" /> Chuyển vào thùng rác
            </Button>
          </template>
          <template v-else>
            <Button
              size="sm"
              variant="default"
              class="h-7 text-xs gap-1"
              :disabled="isBulkDriverActionLoading"
              data-testid="btn-bulk-drivers-restore"
              @click="handleBulkRestoreDrivers"
            >
              <RotateCcw class="w-3.5 h-3.5" /> Khôi phục hàng loạt
            </Button>
          </template>
        </BulkActionBar>

        <div v-if="isLoadingDrivers" class="p-8 text-center text-xs text-muted-foreground">
          <RefreshCw class="w-5 h-5 mx-auto animate-spin mb-2 text-primary" />
          Đang tải danh sách tài xế từ máy chủ...
        </div>

        <div v-else-if="driversError" class="p-6 bg-destructive/10 border border-destructive/20 rounded-lg text-xs text-destructive flex items-center justify-between">
          <div class="flex items-center gap-2">
            <AlertTriangle class="w-4 h-4" />
            <span>{{ driversError }}</span>
          </div>
          <Button variant="outline" size="sm" @click="driverViewMode === 'TRASH' ? fetchTrashedDrivers() : fetchDrivers()" class="text-xs">Thử lại</Button>
        </div>

        <div v-else-if="currentDriversList.length === 0" class="p-12 text-center border border-dashed rounded-xl bg-muted/20">
          <Users class="w-10 h-10 mx-auto text-muted-foreground/50 mb-2" />
          <h3 class="text-sm font-semibold text-foreground">
            {{ driverViewMode === 'TRASH' ? 'Thùng rác tài xế trống' : 'Chưa có tài xế nào' }}
          </h3>
          <p class="text-xs text-muted-foreground mt-1 max-w-sm mx-auto">
            {{ driverViewMode === 'TRASH'
              ? 'Không có tài xế nào trong thùng rác.'
              : 'Nhà xe chưa khai báo tài xế. Hãy thêm bác tài đầu tiên để phục vụ vận hành chuyến đi.' }}
          </p>
          <Button v-if="driverViewMode === 'ACTIVE'" size="sm" class="mt-4 text-xs" @click="openAddDriverModal">
            <Plus class="w-3.5 h-3.5 mr-1" /> Thêm Tài Xế Đầu Tiên
          </Button>
        </div>

        <div v-else class="rounded-2xl border border-border bg-card shadow-sm overflow-hidden">
          <div class="overflow-x-auto">
            <table class="w-full text-left border-collapse text-xs">
              <thead>
                <tr class="bg-muted/40 border-b border-border text-muted-foreground uppercase tracking-wider text-[12px]">
                  <th class="py-3 px-4 w-10">
                    <Checkbox
                      :model-value="isAllDriversSelected"
                      aria-label="Chọn tất cả tài xế"
                      @update:model-value="toggleSelectAllDrivers"
                    />
                  </th>
                  <th class="py-3 px-4 font-semibold">Họ Và Tên Tài Xế</th>
                  <th class="py-3 px-4 font-semibold">Số Điện Thoại</th>
                  <th class="py-3 px-4 font-semibold">Số Bằng Lái (GPLX)</th>
                  <th class="py-3 px-4 font-semibold text-center">Trạng Thái</th>
                  <th class="py-3 px-4 font-semibold text-right">Thao Tác</th>
                </tr>
              </thead>
              <tbody class="divide-y divide-border">
                <tr v-for="d in currentDriversList" :key="d.id" class="hover:bg-muted/30 transition-colors">
                  <td class="py-3.5 px-4">
                    <Checkbox
                      :model-value="selectedDriverIds.includes(d.id)"
                      :aria-label="`Chọn tài xế ${d.fullName}`"
                      @update:model-value="val => toggleDriverSelection(d.id, val)"
                    />
                  </td>
                  <td class="py-3.5 px-4 font-bold text-foreground">{{ d.fullName }}</td>
                  <td class="py-3.5 px-4 font-mono text-primary font-medium">{{ d.phone }}</td>
                  <td class="py-3.5 px-4 font-mono text-muted-foreground">{{ d.licenseNumber }}</td>
                  <td class="py-3.5 px-4 text-center">
                    <Badge
                      :variant="d.status === 'ACTIVE' ? 'default' : 'outline'"
                      :class="d.status === 'ACTIVE' ? 'bg-status-success-bg text-status-success hover:bg-status-success-bg border-status-success/25' : 'bg-muted text-muted-foreground'"
                      class="text-[11px] font-semibold"
                    >
                      {{ d.status === 'ACTIVE' ? 'Đang Hoạt Động' : 'Ngưng Chạy' }}
                    </Badge>
                  </td>
                  <td class="py-3.5 px-4 text-right">
                    <div v-if="driverViewMode === 'ACTIVE'" class="flex items-center justify-end gap-1.5">
                      <Button
                        variant="ghost"
                        size="sm"
                        class="h-7 px-2 text-xs"
                        @click="openEditDriverModal(d)"
                        title="Chỉnh sửa thông tin tài xế"
                      >
                        <Pencil class="w-3.5 h-3.5 mr-1" /> Sửa
                      </Button>
                      <Button
                        variant="ghost"
                        size="sm"
                        class="h-7 px-2 text-xs text-destructive hover:text-destructive hover:bg-destructive/10"
                        title="Chuyển vào thùng rác"
                        @click="handleSoftDeleteDriver(d)"
                      >
                        <Trash2 class="w-3.5 h-3.5 mr-1" /> Xóa tạm
                      </Button>
                    </div>
                    <div v-else class="flex items-center justify-end gap-1.5">
                      <Button
                        variant="outline"
                        size="sm"
                        class="h-7 px-2 text-xs text-primary border-primary/30 hover:bg-primary/10"
                        @click="handleRestoreDriver(d)"
                      >
                        <RotateCcw class="w-3.5 h-3.5 mr-1" /> Khôi phục
                      </Button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </TabsContent>
    </Tabs>

    <!-- MODAL 1: ADD / EDIT VEHICLE (Dialog) -->
    <Dialog :open="isVehicleModalOpen" @update:open="isVehicleModalOpen = $event">
      <DialogContent class="sm:max-w-[500px]">
        <DialogHeader>
          <DialogTitle class="text-base font-bold text-foreground flex items-center gap-2">
            <Car class="w-4 h-4 text-primary" />
            <span>{{ isEditingVehicle ? 'Cập Nhật Hồ Sơ Phương Tiện' : 'Thêm Phương Tiện Mới Vào Đội Xe' }}</span>
          </DialogTitle>
          <DialogDescription class="text-xs text-muted-foreground">
            Thông tin kỹ thuật cấu hình ghế phục vụ sơ đồ đặt chỗ thời gian thực.
          </DialogDescription>
        </DialogHeader>

        <div v-if="vehicleFormError" class="p-3 bg-destructive/10 border border-destructive/20 rounded-md text-xs text-destructive">
          {{ vehicleFormError }}
        </div>

        <div class="space-y-3.5 py-2">
          <div>
            <label class="text-xs font-semibold text-foreground">Biển số xe đăng ký <span class="text-destructive">*</span></label>
            <Input
              v-model="vehicleForm.plateNumber"
              placeholder="VD: 29B-888.99"
              class="mt-1 font-mono uppercase text-xs font-bold"
              :disabled="isSavingVehicle"
            />
          </div>

          <div>
            <label class="text-xs font-semibold text-foreground">Dòng xe / Model xe <span class="text-destructive">*</span></label>
            <Input
              v-model="vehicleForm.modelName"
              placeholder="VD: Thaco Mobihome 2024"
              class="mt-1 text-xs"
              :disabled="isSavingVehicle"
            />
          </div>

          <div>
            <label class="text-xs font-semibold text-foreground">Phân loại khoang xe</label>
            <select
              v-model="vehicleForm.vehicleType"
              class="mt-1 w-full h-9 px-3 rounded-md border border-input bg-background text-xs text-foreground focus:ring-1 focus:ring-primary focus:outline-none"
              :disabled="isSavingVehicle"
            >
              <option value="SLEEPER">Giường Nằm Cao Cấp (SLEEPER)</option>
              <option value="LIMOUSINE">Limousine VIP Phòng Đôi (LIMOUSINE)</option>
              <option value="SEAT">Ghế Ngồi Tiêu Chuẩn (SEAT)</option>
            </select>
          </div>

          <div class="grid grid-cols-3 gap-3">
            <div>
              <label class="text-xs font-semibold text-foreground">Hàng ghế</label>
              <Input
                v-model.number="vehicleForm.seatRows"
                type="number"
                min="1"
                class="mt-1 text-xs tabular-nums"
                :disabled="isSavingVehicle"
                @input="updateSeatCalculation"
              />
            </div>
            <div>
              <label class="text-xs font-semibold text-foreground">Ghế / Hàng</label>
              <Input
                v-model.number="vehicleForm.seatsPerRow"
                type="number"
                min="1"
                class="mt-1 text-xs tabular-nums"
                :disabled="isSavingVehicle"
                @input="updateSeatCalculation"
              />
            </div>
            <div>
              <label class="text-xs font-semibold text-foreground">Tổng chỗ</label>
              <Input
                v-model.number="vehicleForm.totalSeats"
                type="number"
                class="mt-1 text-xs tabular-nums font-bold"
                disabled
              />
            </div>
          </div>

          <div>
            <label class="text-xs font-semibold text-foreground">Số hàng ghế VIP (Từ hàng đầu)</label>
            <Input
              v-model.number="vehicleForm.vipRows"
              type="number"
              min="0"
              class="mt-1 text-xs tabular-nums"
              :disabled="isSavingVehicle"
            />
            <p class="text-[12px] text-muted-foreground mt-1">
              Các ghế thuộc hàng VIP sẽ được đánh dấu phụ thu giá vé trong cấu hình tuyến.
            </p>
          </div>
        </div>

        <DialogFooter class="gap-2 sm:gap-0">
          <Button variant="outline" size="sm" @click="isVehicleModalOpen = false" :disabled="isSavingVehicle" class="text-xs">
            Hủy Bỏ
          </Button>
          <Button size="sm" @click="handleSaveVehicle" :disabled="isSavingVehicle" class="text-xs">
            <RefreshCw v-if="isSavingVehicle" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            {{ isEditingVehicle ? 'Lưu Cập Nhật' : 'Lưu Phương Tiện' }}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- MODAL 2: ADD / EDIT DRIVER (Dialog) -->
    <Dialog :open="isDriverModalOpen" @update:open="isDriverModalOpen = $event">
      <DialogContent class="sm:max-w-[460px]">
        <DialogHeader>
          <DialogTitle class="text-base font-bold text-foreground flex items-center gap-2">
            <Users class="w-4 h-4 text-primary" />
            <span>{{ isEditingDriver ? 'Cập Nhật Hồ Sơ Bác Tài' : 'Thêm Bác Tài Mới' }}</span>
          </DialogTitle>
          <DialogDescription class="text-xs text-muted-foreground">
            Thông tin định danh và số giấy phép lái xe phục vụ điều độ chuyến an toàn.
          </DialogDescription>
        </DialogHeader>

        <div v-if="driverFormError" class="p-3 bg-destructive/10 border border-destructive/20 rounded-md text-xs text-destructive">
          {{ driverFormError }}
        </div>

        <div class="space-y-3.5 py-2">
          <div>
            <label class="text-xs font-semibold text-foreground">Họ và tên tài xế <span class="text-destructive">*</span></label>
            <Input
              v-model="driverForm.fullName"
              placeholder="VD: Nguyễn Văn Tuấn"
              class="mt-1 text-xs font-semibold"
              :disabled="isSavingDriver"
            />
          </div>

          <div>
            <label class="text-xs font-semibold text-foreground">Số điện thoại di động <span class="text-destructive">*</span></label>
            <Input
              v-model="driverForm.phone"
              type="tel"
              placeholder="VD: 0987654321"
              class="mt-1 font-mono text-xs"
              :disabled="isSavingDriver"
            />
          </div>

          <div>
            <label class="text-xs font-semibold text-foreground">Số GPLX (Hạng D / E) <span class="text-destructive">*</span></label>
            <Input
              v-model="driverForm.licenseNumber"
              placeholder="VD: GPLX-790123456"
              class="mt-1 font-mono uppercase text-xs"
              :disabled="isSavingDriver"
            />
          </div>
        </div>

        <DialogFooter class="gap-2 sm:gap-0">
          <Button variant="outline" size="sm" @click="isDriverModalOpen = false" :disabled="isSavingDriver" class="text-xs">
            Hủy Bỏ
          </Button>
          <Button size="sm" @click="handleSaveDriver" :disabled="isSavingDriver" class="text-xs">
            <RefreshCw v-if="isSavingDriver" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            {{ isEditingDriver ? 'Lưu Cập Nhật' : 'Thêm Tài Xế' }}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- ALERT DIALOG: VEHICLE STATUS TOGGLE CONFIRMATION -->
    <AlertDialog :open="isStatusConfirmOpen" @update:open="isStatusConfirmOpen = $event">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="text-base font-bold text-foreground flex items-center gap-2">
            <AlertTriangle class="w-4 h-4 text-status-warning" />
            <span>Xác nhận thay đổi trạng thái phương tiện</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs text-muted-foreground space-y-2">
            <p v-if="selectedVehicleForStatus?.status === 'ACTIVE'">
              Bạn có chắc muốn chuyển xe <strong class="text-foreground">{{ selectedVehicleForStatus?.plateNumber }}</strong> sang trạng thái <strong>Bảo Dưỡng</strong>?
              Xe đang bảo dưỡng sẽ tạm thời không thể gắn vào các chuyến mới.
            </p>
            <p v-else>
              Bạn có chắc muốn kích hoạt lại xe <strong class="text-foreground">{{ selectedVehicleForStatus?.plateNumber }}</strong> vào hoạt động?
            </p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isUpdatingStatus" class="text-xs">Hủy</AlertDialogCancel>
          <AlertDialogAction
            :disabled="isUpdatingStatus"
            class="text-xs bg-primary hover:bg-primary/90 text-primary-foreground"
            @click="handleToggleVehicleStatus"
          >
            <RefreshCw v-if="isUpdatingStatus" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Xác Nhận Thay Đổi
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- MODAL 3: BULK ADD VEHICLES -->
    <Dialog :open="isBulkVehicleModalOpen" @update:open="isBulkVehicleModalOpen = $event">
      <DialogContent class="sm:max-w-4xl" data-testid="bulk-add-vehicles-modal">
        <DialogHeader>
          <DialogTitle class="text-base font-bold text-foreground flex items-center gap-2">
            <Layers class="w-4 h-4 text-primary" />
            <span>Thêm nhiều xe (Nhập nhanh hàng loạt)</span>
          </DialogTitle>
          <DialogDescription class="text-xs text-muted-foreground">
            Nhập thông số nhiều phương tiện cùng lúc để đăng ký vào đội xe.
          </DialogDescription>
        </DialogHeader>

        <div v-if="bulkVehicleFormError" class="p-3 bg-destructive/10 border border-destructive/20 rounded-md text-xs text-destructive">
          {{ bulkVehicleFormError }}
        </div>

        <div class="max-h-[55vh] overflow-y-auto space-y-3 py-2 pr-1">
          <div
            v-for="(row, idx) in bulkVehicleRows"
            :key="idx"
            class="p-3 rounded-xl border border-border bg-muted/20 space-y-2.5"
          >
            <div class="flex items-center justify-between">
              <span class="text-xs font-semibold text-foreground">Xe #{{ idx + 1 }}</span>
              <Button
                v-if="bulkVehicleRows.length > 1"
                type="button"
                variant="ghost"
                size="sm"
                class="h-6 px-2 text-xs text-muted-foreground hover:text-destructive"
                @click="removeBulkVehicleRow(idx)"
              >
                <X class="w-3.5 h-3.5 mr-1" /> Xóa dòng
              </Button>
            </div>

            <div class="grid grid-cols-1 sm:grid-cols-6 gap-2.5">
              <div class="sm:col-span-1">
                <label class="text-[11px] font-medium text-muted-foreground">Biển số *</label>
                <Input
                  v-model="row.plateNumber"
                  placeholder="29B-123.45"
                  class="mt-1 h-8 text-xs font-mono uppercase"
                  :disabled="isSavingBulkVehicles"
                />
              </div>
              <div class="sm:col-span-2">
                <label class="text-[11px] font-medium text-muted-foreground">Dòng xe / Model *</label>
                <Input
                  v-model="row.modelName"
                  placeholder="Thaco Mobihome"
                  class="mt-1 h-8 text-xs"
                  :disabled="isSavingBulkVehicles"
                />
              </div>
              <div class="sm:col-span-1">
                <label class="text-[11px] font-medium text-muted-foreground">Loại xe</label>
                <select
                  v-model="row.vehicleType"
                  class="mt-1 w-full h-8 px-2 rounded-md border border-input bg-background text-xs text-foreground"
                  :disabled="isSavingBulkVehicles"
                >
                  <option value="SLEEPER">Giường nằm</option>
                  <option value="LIMOUSINE">Limousine</option>
                  <option value="SEAT">Ghế ngồi</option>
                </select>
              </div>
              <div class="grid grid-cols-3 gap-1.5 sm:col-span-2">
                <div>
                  <label class="text-[11px] font-medium text-muted-foreground">Hàng</label>
                  <Input
                    v-model.number="row.seatRows"
                    type="number"
                    min="1"
                    class="mt-1 h-8 text-xs tabular-nums"
                    :disabled="isSavingBulkVehicles"
                    @input="updateBulkVehicleRowSeats(row)"
                  />
                </div>
                <div>
                  <label class="text-[11px] font-medium text-muted-foreground">Ghế/hàng</label>
                  <Input
                    v-model.number="row.seatsPerRow"
                    type="number"
                    min="1"
                    class="mt-1 h-8 text-xs tabular-nums"
                    :disabled="isSavingBulkVehicles"
                    @input="updateBulkVehicleRowSeats(row)"
                  />
                </div>
                <div>
                  <label class="text-[11px] font-medium text-muted-foreground">VIP (Tổng {{ row.totalSeats }})</label>
                  <Input
                    v-model.number="row.vipRows"
                    type="number"
                    min="0"
                    class="mt-1 h-8 text-xs tabular-nums"
                    :disabled="isSavingBulkVehicles"
                  />
                </div>
              </div>
            </div>
          </div>
        </div>

        <div class="flex items-center justify-between pt-1">
          <Button
            type="button"
            variant="outline"
            size="sm"
            class="text-xs"
            :disabled="isSavingBulkVehicles"
            @click="addBulkVehicleRow"
          >
            <Plus class="w-3.5 h-3.5 mr-1" /> Thêm dòng xe
          </Button>
          <span class="text-xs text-muted-foreground">Tổng cộng: {{ bulkVehicleRows.length }} xe</span>
        </div>

        <DialogFooter class="gap-2 sm:gap-0">
          <Button variant="outline" size="sm" @click="isBulkVehicleModalOpen = false" :disabled="isSavingBulkVehicles" class="text-xs">
            Hủy Bỏ
          </Button>
          <Button size="sm" @click="handleBulkCreateVehicles" :disabled="isSavingBulkVehicles" class="text-xs">
            <RefreshCw v-if="isSavingBulkVehicles" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Lưu {{ bulkVehicleRows.length }} Phương Tiện
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- MODAL 4: BULK ADD DRIVERS -->
    <Dialog :open="isBulkDriverModalOpen" @update:open="isBulkDriverModalOpen = $event">
      <DialogContent class="sm:max-w-3xl" data-testid="bulk-add-drivers-modal">
        <DialogHeader>
          <DialogTitle class="text-base font-bold text-foreground flex items-center gap-2">
            <Layers class="w-4 h-4 text-primary" />
            <span>Thêm nhiều tài xế (Nhập nhanh hàng loạt)</span>
          </DialogTitle>
          <DialogDescription class="text-xs text-muted-foreground">
            Nhập thông tin nhiều tài xế cùng lúc để bổ sung vào đội ngũ vận hành.
          </DialogDescription>
        </DialogHeader>

        <div v-if="bulkDriverFormError" class="p-3 bg-destructive/10 border border-destructive/20 rounded-md text-xs text-destructive">
          {{ bulkDriverFormError }}
        </div>

        <div class="max-h-[55vh] overflow-y-auto space-y-3 py-2 pr-1">
          <div
            v-for="(row, idx) in bulkDriverRows"
            :key="idx"
            class="p-3 rounded-xl border border-border bg-muted/20 space-y-2.5"
          >
            <div class="flex items-center justify-between">
              <span class="text-xs font-semibold text-foreground">Tài xế #{{ idx + 1 }}</span>
              <Button
                v-if="bulkDriverRows.length > 1"
                type="button"
                variant="ghost"
                size="sm"
                class="h-6 px-2 text-xs text-muted-foreground hover:text-destructive"
                @click="removeBulkDriverRow(idx)"
              >
                <X class="w-3.5 h-3.5 mr-1" /> Xóa dòng
              </Button>
            </div>

            <div class="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
              <div>
                <label class="text-[11px] font-medium text-muted-foreground">Họ và tên *</label>
                <Input
                  v-model="row.fullName"
                  placeholder="Nguyễn Văn Tuấn"
                  class="mt-1 h-8 text-xs"
                  :disabled="isSavingBulkDrivers"
                />
              </div>
              <div>
                <label class="text-[11px] font-medium text-muted-foreground">Số điện thoại *</label>
                <Input
                  v-model="row.phone"
                  type="tel"
                  placeholder="0987654321"
                  class="mt-1 h-8 text-xs font-mono"
                  :disabled="isSavingBulkDrivers"
                />
              </div>
              <div>
                <label class="text-[11px] font-medium text-muted-foreground">Số GPLX *</label>
                <Input
                  v-model="row.licenseNumber"
                  placeholder="GPLX-790123456"
                  class="mt-1 h-8 text-xs font-mono uppercase"
                  :disabled="isSavingBulkDrivers"
                />
              </div>
            </div>
          </div>
        </div>

        <div class="flex items-center justify-between pt-1">
          <Button
            type="button"
            variant="outline"
            size="sm"
            class="text-xs"
            :disabled="isSavingBulkDrivers"
            @click="addBulkDriverRow"
          >
            <Plus class="w-3.5 h-3.5 mr-1" /> Thêm dòng tài xế
          </Button>
          <span class="text-xs text-muted-foreground">Tổng cộng: {{ bulkDriverRows.length }} tài xế</span>
        </div>

        <DialogFooter class="gap-2 sm:gap-0">
          <Button variant="outline" size="sm" @click="isBulkDriverModalOpen = false" :disabled="isSavingBulkDrivers" class="text-xs">
            Hủy Bỏ
          </Button>
          <Button size="sm" @click="handleBulkCreateDrivers" :disabled="isSavingBulkDrivers" class="text-xs">
            <RefreshCw v-if="isSavingBulkDrivers" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Lưu {{ bulkDriverRows.length }} Tài Xế
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- BULK RESULT DIALOG -->
    <BulkResultDialog
      :open="isBulkResultOpen"
      :title="bulkResultTitle"
      :result="bulkResultData"
      @update:open="isBulkResultOpen = $event"
    />
  </div>
</template>
