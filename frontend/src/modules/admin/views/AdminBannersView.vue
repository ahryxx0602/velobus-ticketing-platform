<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import { toast } from 'vue-sonner'
import {
  Image as ImageIcon,
  Plus,
  Pencil,
  Trash2,
  CheckCircle2,
  AlertTriangle,
  ExternalLink,
  RefreshCw,
  Loader2,
  Filter,
  Ban,
  AlertCircle,
  Search,
  ChevronLeft,
  ChevronRight,
  X,
  RotateCcw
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
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import FirebaseUploader from '@/shared/components/FirebaseUploader.vue'
import BulkActionBar from '@/shared/components/BulkActionBar.vue'
import BulkResultDialog from '@/shared/components/BulkResultDialog.vue'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'

const { hasPermission, isSuperAdmin } = useAdminPermissions()

const activeTab = ref('ACTIVE')
const trashedBanners = ref([])
const trashedLoading = ref(false)
const trashedError = ref('')
const selectedBannerIds = ref([])
const isBulkMutating = ref(false)
const bulkResultOpen = ref(false)
const bulkResultTitle = ref('Kết quả xử lý hàng loạt')
const bulkResultData = ref(null)
const isBulkSoftDeleteOpen = ref(false)
const hardDeleteTarget = ref(null)
const isBulkHardDeleteOpen = ref(false)
const bulkRejectDialog = ref({
  isOpen: false,
  reason: '',
  error: ''
})

const banners = ref([])
const isLoading = ref(false)
const loadError = ref('')
const selectedStatusFilter = ref('ALL')

const uploaderRef = ref(null)

// D1-PRE-03: Actual supported positions in backend BannerPosition enum
const BANNER_POSITIONS = [
  { value: 'HOMEPAGE_HERO', label: 'Hero Carousel (Đầu trang chủ)' },
  { value: 'HOMEPAGE_BANNER', label: 'Banner Thân Trang (Giữa trang chủ)' },
  { value: 'SEARCH_SIDEBAR', label: 'Cột Bên Tìm Kiếm (Trang tìm vé)' }
]

// D1-PRE-01: Remove all production fallback fixtures. Real authoritative API only.
async function fetchBanners() {
  if (!hasPermission('BANNER_VIEW')) {
    loadError.value = 'Bạn không có quyền xem danh sách banner quảng cáo (Yêu cầu BANNER_VIEW).'
    return
  }

  isLoading.value = true
  loadError.value = ''
  try {
    const statusParam = selectedStatusFilter.value !== 'ALL' ? selectedStatusFilter.value : null
    const res = await adminApi.getBanners(statusParam)
    
    // Validate response schema
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (!Array.isArray(data)) {
      throw new Error('Dữ liệu danh sách banner từ máy chủ không hợp lệ hoặc sai cấu trúc.')
    }
    banners.value = data
  } catch (err) {
    const status = err?.response?.status
    if (status === 403 || status === 401) {
      loadError.value = 'Truy cập bị từ chối: Phiên đăng nhập hết hạn hoặc thiếu quyền BANNER_VIEW.'
    } else {
      loadError.value = err?.response?.data?.message || err?.message || 'Không thể kết nối đến máy chủ để tải danh sách banner.'
    }
    banners.value = []
  } finally {
    isLoading.value = false
  }
}

onMounted(() => {
  fetchBanners()
})

// =========================================================================
// BANNER SEARCH, FILTER & PAGINATION
// =========================================================================
const bannerSearchQuery = ref('')
const bannerCurrentPage = ref(1)
const bannerPageSize = ref(10)

const filteredBanners = computed(() => {
  let list = banners.value
  if (selectedStatusFilter.value !== 'ALL') {
    list = list.filter(b => b.status === selectedStatusFilter.value)
  }
  if (bannerSearchQuery.value.trim()) {
    const q = bannerSearchQuery.value.trim().toLowerCase()
    list = list.filter(b =>
      (b.title && b.title.toLowerCase().includes(q)) ||
      (b.operatorName && b.operatorName.toLowerCase().includes(q)) ||
      (b.position && b.position.toLowerCase().includes(q)) ||
      (b.targetUrl && b.targetUrl.toLowerCase().includes(q))
    )
  }
  return list
})

watch([bannerSearchQuery, selectedStatusFilter, bannerPageSize], () => {
  bannerCurrentPage.value = 1
})

const bannerTotalPages = computed(() => {
  return Math.max(1, Math.ceil(filteredBanners.value.length / bannerPageSize.value))
})

const paginatedBanners = computed(() => {
  const start = (bannerCurrentPage.value - 1) * bannerPageSize.value
  return filteredBanners.value.slice(start, start + bannerPageSize.value)
})

// Modal Form State: Create / Edit
const isFormModalOpen = ref(false)
const isSubmitting = ref(false)
const editingBanner = ref(null)
const bannerForm = ref({
  title: '',
  imageUrl: '',
  targetUrl: '',
  position: 'HOMEPAGE_HERO',
  priority: 1
})
const formError = ref('')

function openCreateBannerModal() {
  editingBanner.value = null
  formError.value = ''
  // D1-PRE-01: No default sample Unsplash image or fabricated target URL
  bannerForm.value = {
    title: '',
    imageUrl: '',
    targetUrl: '',
    position: 'HOMEPAGE_HERO',
    priority: 1
  }
  isFormModalOpen.value = true
}

function openEditBannerModal(b) {
  editingBanner.value = b
  formError.value = ''
  bannerForm.value = {
    title: b.title || '',
    imageUrl: b.imageUrl || '',
    targetUrl: b.targetUrl || '',
    position: b.position || 'HOMEPAGE_HERO',
    priority: b.priority !== undefined ? b.priority : 1
  }
  isFormModalOpen.value = true
}

function closeFormModal() {
  if (isSubmitting.value) return
  isFormModalOpen.value = false
  editingBanner.value = null
  formError.value = ''
}

// D1-PRE-02: Authoritative mutations without optimistic unshift or swallowed errors
async function handleSaveBanner() {
  formError.value = ''

  if (uploaderRef.value?.uploading) {
    formError.value = 'Tệp ảnh đang được tải lên máy chủ. Vui lòng chờ hoàn tất trước khi lưu.'
    return
  }

  if (!bannerForm.value.title.trim()) {
    formError.value = 'Vui lòng nhập tiêu đề chiến dịch quảng cáo.'
    return
  }

  if (!bannerForm.value.imageUrl.trim()) {
    formError.value = 'Vui lòng cung cấp URL hoặc tải ảnh banner lên máy chủ.'
    return
  }

  if (bannerForm.value.targetUrl.trim() && !bannerForm.value.targetUrl.startsWith('https://')) {
    formError.value = 'Đường dẫn liên kết phải bắt đầu bằng giao thức an toàn https://'
    return
  }

  isSubmitting.value = true
  try {
    if (!editingBanner.value) {
      // D1-PRE-03: Use actual BannerCommand
      const payload = {
        title: bannerForm.value.title.trim(),
        imageUrl: bannerForm.value.imageUrl.trim(),
        targetUrl: bannerForm.value.targetUrl.trim() || 'https://velobus.vn',
        position: bannerForm.value.position,
        priority: Number(bannerForm.value.priority) || 1
      }
      await adminApi.createPlatformBanner(payload)
      toast.success('Đã tạo mới banner sàn thành công trên hệ thống.')
      isFormModalOpen.value = false
      await fetchBanners()
    } else {
      // Preserve unexposed fields (startDate, endDate, priority)
      const payload = {
        title: bannerForm.value.title.trim(),
        imageUrl: bannerForm.value.imageUrl.trim(),
        targetUrl: bannerForm.value.targetUrl.trim(),
        position: bannerForm.value.position,
        priority: Number(bannerForm.value.priority) || 1,
        startDate: editingBanner.value.startDate || null,
        endDate: editingBanner.value.endDate || null
      }
      await adminApi.updateBanner(editingBanner.value.id, payload)
      toast.success(`Cập nhật banner #${editingBanner.value.id} thành công.`)
      isFormModalOpen.value = false
      await fetchBanners()
    }
  } catch (err) {
    formError.value = err?.response?.data?.message || err?.message || 'Không thể lưu thông tin banner do lỗi từ máy chủ.'
    toast.error(formError.value)
    // Retain form modal and user inputs on failure
  } finally {
    isSubmitting.value = false
  }
}

// Moderation Action: Approve
const approveDialogState = ref({
  isOpen: false,
  banner: null,
  isProcessing: false,
  error: ''
})

function confirmApproveBanner(b) {
  approveDialogState.value = {
    isOpen: true,
    banner: b,
    isProcessing: false,
    error: ''
  }
}

async function executeApproveBanner() {
  const b = approveDialogState.value.banner
  if (!b) return
  approveDialogState.value.isProcessing = true
  approveDialogState.value.error = ''
  try {
    await adminApi.approveBanner(b.id)
    toast.success(`Đã phê duyệt hiển thị banner #${b.id}.`)
    approveDialogState.value.isOpen = false
    await fetchBanners()
  } catch (err) {
    approveDialogState.value.error = err?.response?.data?.message || err?.message || 'Phê duyệt banner thất bại.'
    toast.error(approveDialogState.value.error)
  } finally {
    approveDialogState.value.isProcessing = false
  }
}

// Moderation Action: Reject with Reason
const rejectDialogState = ref({
  isOpen: false,
  banner: null,
  reason: '',
  error: '',
  isProcessing: false
})

function confirmRejectBanner(b) {
  rejectDialogState.value = {
    isOpen: true,
    banner: b,
    reason: '',
    error: '',
    isProcessing: false
  }
}

async function executeRejectBanner() {
  const b = rejectDialogState.value.banner
  if (!b) return
  if (!rejectDialogState.value.reason.trim()) {
    rejectDialogState.value.error = 'Vui lòng nêu rõ lý do từ chối để thông báo cho đối tác.'
    return
  }
  rejectDialogState.value.isProcessing = true
  rejectDialogState.value.error = ''
  try {
    await adminApi.rejectBanner(b.id, rejectDialogState.value.reason.trim())
    toast.success(`Đã từ chối và gỡ bỏ banner #${b.id}.`)
    rejectDialogState.value.isOpen = false
    await fetchBanners()
  } catch (err) {
    rejectDialogState.value.error = err?.response?.data?.message || err?.message || 'Từ chối banner thất bại.'
    toast.error(rejectDialogState.value.error)
  } finally {
    rejectDialogState.value.isProcessing = false
  }
}

// Delete Action
const deleteDialogState = ref({
  isOpen: false,
  banner: null,
  isProcessing: false,
  error: ''
})

function confirmDeleteBanner(b) {
  deleteDialogState.value = {
    isOpen: true,
    banner: b,
    isProcessing: false,
    error: ''
  }
}

async function executeDeleteBanner() {
  const b = deleteDialogState.value.banner
  if (!b) return
  deleteDialogState.value.isProcessing = true
  deleteDialogState.value.error = ''
  try {
    const numId = Number(b.id)
    await adminApi.deleteBanner(b.id)
    selectedBannerIds.value = selectedBannerIds.value.filter(id => id !== numId)
    toast.success(`Đã chuyển banner #${b.id} vào thùng rác.`)
    deleteDialogState.value.isOpen = false
    await fetchBanners()
  } catch (err) {
    deleteDialogState.value.error = err?.response?.data?.message || err?.message || 'Không thể xóa banner.'
    toast.error(deleteDialogState.value.error)
  } finally {
    deleteDialogState.value.isProcessing = false
  }
}

function getStatusBadgeVariant(status) {
  switch (status) {
    case 'ACTIVE':
      return 'bg-status-success-bg text-status-success border-status-success/25   '
    case 'PENDING_APPROVAL':
      return 'bg-status-warning-bg text-status-warning border-status-warning/25   '
    case 'REJECTED':
      return 'bg-status-danger-bg text-status-danger border-status-danger/25   '
    case 'EXPIRED':
    default:
      return 'bg-muted text-muted-foreground border-border'
  }
}

function getStatusLabel(status) {
  switch (status) {
    case 'ACTIVE':
      return 'Đang Hiển Thị'
    case 'PENDING_APPROVAL':
      return 'Chờ Duyệt'
    case 'REJECTED':
      return 'Bị Từ Chối'
    case 'EXPIRED':
      return 'Hết Hạn'
    default:
      return status || 'Không rõ'
  }
}

function getPositionLabel(pos) {
  const found = BANNER_POSITIONS.find(p => p.value === pos)
  return found ? found.label : (pos || 'HOMEPAGE_HERO')
}

async function fetchTrashedBanners() {
  if (!hasPermission('BANNER_VIEW')) return
  trashedLoading.value = true
  trashedError.value = ''
  try {
    const res = await adminApi.getTrashedBanners()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    trashedBanners.value = Array.isArray(data) ? data : []
  } catch (err) {
    trashedError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách banner trong thùng rác.'
    trashedBanners.value = []
  } finally {
    trashedLoading.value = false
  }
}

function switchTab(tab) {
  activeTab.value = tab
  selectedBannerIds.value = []
  if (tab === 'TRASH') {
    fetchTrashedBanners()
  } else {
    fetchBanners()
  }
}

function refreshCurrentTab() {
  if (activeTab.value === 'TRASH') {
    fetchTrashedBanners()
  } else {
    fetchBanners()
  }
}

const currentVisibleBanners = computed(() => {
  return activeTab.value === 'TRASH' ? trashedBanners.value : paginatedBanners.value
})

const isAllCurrentSelected = computed(() => {
  const list = currentVisibleBanners.value
  if (list.length === 0) return false
  return list.every(b => selectedBannerIds.value.includes(Number(b.id)))
})

function toggleSelectAllCurrent(checked) {
  const list = currentVisibleBanners.value
  if (checked) {
    const ids = new Set(selectedBannerIds.value)
    list.forEach(b => ids.add(Number(b.id)))
    selectedBannerIds.value = Array.from(ids)
  } else {
    const visibleSet = new Set(list.map(b => Number(b.id)))
    selectedBannerIds.value = selectedBannerIds.value.filter(id => !visibleSet.has(id))
  }
}

function toggleBannerSelection(b, checked) {
  const numId = Number(b.id)
  if (checked) {
    if (!selectedBannerIds.value.includes(numId)) {
      selectedBannerIds.value = [...selectedBannerIds.value, numId]
    }
  } else {
    selectedBannerIds.value = selectedBannerIds.value.filter(id => id !== numId)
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

async function handleBulkApproveBanners() {
  if (!hasPermission('BANNER_APPROVE_REJECT') || selectedBannerIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkApproveBanners(selectedBannerIds.value)
    selectedBannerIds.value = []
    showBulkResult('Kết quả duyệt hàng loạt banner', res)
    await fetchBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi duyệt hàng loạt banner.')
  } finally {
    isBulkMutating.value = false
  }
}

function openBulkRejectDialog() {
  bulkRejectDialog.value = { isOpen: true, reason: '', error: '' }
}

async function executeBulkRejectBanners() {
  if (!bulkRejectDialog.value.reason.trim()) {
    bulkRejectDialog.value.error = 'Vui lòng nhập lý do từ chối.'
    return
  }
  isBulkMutating.value = true
  bulkRejectDialog.value.error = ''
  try {
    const res = await adminApi.bulkRejectBanners(selectedBannerIds.value, bulkRejectDialog.value.reason.trim())
    bulkRejectDialog.value.isOpen = false
    selectedBannerIds.value = []
    showBulkResult('Kết quả từ chối hàng loạt banner', res)
    await fetchBanners()
  } catch (err) {
    bulkRejectDialog.value.error = err?.response?.data?.message || err?.message || 'Từ chối hàng loạt thất bại.'
  } finally {
    isBulkMutating.value = false
  }
}

async function executeBulkSoftDeleteBanners() {
  if (!hasPermission('BANNER_CREATE_DELETE') || selectedBannerIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkSoftDeleteBanners(selectedBannerIds.value)
    isBulkSoftDeleteOpen.value = false
    selectedBannerIds.value = []
    showBulkResult('Kết quả chuyển banner vào thùng rác', res)
    await fetchBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi xóa hàng loạt banner.')
  } finally {
    isBulkMutating.value = false
  }
}

async function handleRestoreBanner(b) {
  if (!hasPermission('BANNER_CREATE_DELETE')) return
  isBulkMutating.value = true
  try {
    const numId = Number(b.id)
    await adminApi.restoreBanner(b.id)
    selectedBannerIds.value = selectedBannerIds.value.filter(id => id !== numId)
    toast.success(`Đã khôi phục banner #${b.id}`)
    await fetchTrashedBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể khôi phục banner.')
  } finally {
    isBulkMutating.value = false
  }
}

async function handleBulkRestoreBanners() {
  if (!hasPermission('BANNER_CREATE_DELETE') || selectedBannerIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkRestoreBanners(selectedBannerIds.value)
    selectedBannerIds.value = []
    showBulkResult('Kết quả khôi phục banner', res)
    await fetchTrashedBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi khôi phục hàng loạt banner.')
  } finally {
    isBulkMutating.value = false
  }
}

async function executeHardDeleteBanner() {
  if (!isSuperAdmin.value || !hardDeleteTarget.value) return
  isBulkMutating.value = true
  try {
    const numId = Number(hardDeleteTarget.value.id)
    await adminApi.hardDeleteBanner(hardDeleteTarget.value.id)
    selectedBannerIds.value = selectedBannerIds.value.filter(id => id !== numId)
    toast.success(`Đã xóa vĩnh viễn banner #${hardDeleteTarget.value.id}`)
    hardDeleteTarget.value = null
    await fetchTrashedBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể xóa vĩnh viễn banner.')
  } finally {
    isBulkMutating.value = false
  }
}

async function executeBulkHardDeleteBanners() {
  if (!isSuperAdmin.value || selectedBannerIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkHardDeleteBanners(selectedBannerIds.value)
    isBulkHardDeleteOpen.value = false
    selectedBannerIds.value = []
    showBulkResult('Kết quả xóa vĩnh viễn banner', res)
    await fetchTrashedBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi xóa vĩnh viễn hàng loạt banner.')
  } finally {
    isBulkMutating.value = false
  }
}
</script>

<template>
  <div class="space-y-6">
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl sm:text-[28px] font-extrabold tracking-[-0.03em] text-foreground flex items-center gap-2">
          <ImageIcon class="w-6 h-6 text-primary" />
          <span>Kiểm Duyệt Banner Quảng Cáo Toàn Sàn</span>
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Phê duyệt nội dung hình ảnh, tạo mới/sửa/xóa Banner truyền thông của sàn và kiểm tra tính an toàn điều hướng trên Hero Carousel.
        </p>
      </div>

      <div class="flex flex-wrap items-center gap-2">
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
          variant="outline"
          size="sm"
          class="h-9 gap-1.5"
          :disabled="isLoading || trashedLoading"
          @click="refreshCurrentTab"
        >
          <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': isLoading || trashedLoading }" />
          <span>Làm mới</span>
        </Button>

        <Button
          v-if="activeTab === 'ACTIVE' && hasPermission('BANNER_CREATE_DELETE')"
          type="button"
          data-testid="create-banner-btn"
          size="sm"
          class="h-9 gap-1.5 font-semibold"
          @click="openCreateBannerModal"
        >
          <Plus class="w-4 h-4" />
          <span>Tạo Banner Sàn Mới</span>
        </Button>
      </div>
    </div>

    <!-- Bulk Action Bar -->
    <BulkActionBar
      :selected-count="selectedBannerIds.length"
      item-label="banner"
      @clear="selectedBannerIds = []"
    >
      <template v-if="activeTab === 'ACTIVE'">
        <Button
          v-if="hasPermission('BANNER_APPROVE_REJECT')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1 text-status-success border-status-success/25"
          data-testid="btn-bulk-approve-banners"
          :disabled="isBulkMutating"
          @click="handleBulkApproveBanners"
        >
          <CheckCircle2 class="w-3.5 h-3.5" />
          <span>Duyệt hàng loạt</span>
        </Button>
        <Button
          v-if="hasPermission('BANNER_APPROVE_REJECT')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1 text-status-danger border-status-danger/25"
          data-testid="btn-bulk-reject-banners"
          :disabled="isBulkMutating"
          @click="openBulkRejectDialog"
        >
          <Ban class="w-3.5 h-3.5" />
          <span>Từ chối</span>
        </Button>
        <Button
          v-if="hasPermission('BANNER_CREATE_DELETE')"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-soft-delete-banners"
          :disabled="isBulkMutating"
          @click="isBulkSoftDeleteOpen = true"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Chuyển vào thùng rác</span>
        </Button>
      </template>
      <template v-else>
        <Button
          v-if="hasPermission('BANNER_CREATE_DELETE')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-restore-banners"
          :disabled="isBulkMutating"
          @click="handleBulkRestoreBanners"
        >
          <RotateCcw class="w-3.5 h-3.5" />
          <span>Khôi phục</span>
        </Button>
        <Button
          v-if="isSuperAdmin"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-hard-delete-banners"
          :disabled="isBulkMutating"
          @click="isBulkHardDeleteOpen = true"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Xóa vĩnh viễn</span>
        </Button>
      </template>
    </BulkActionBar>

    <!-- Trash Tab Content -->
    <template v-if="activeTab === 'TRASH'">
      <Alert v-if="trashedError" variant="destructive" class="py-3">
        <AlertTriangle class="w-4 h-4" />
        <AlertTitle class="text-xs font-semibold">Lỗi tải thùng rác banner</AlertTitle>
        <AlertDescription class="text-xs flex items-center justify-between gap-4 mt-1">
          <span>{{ trashedError }}</span>
          <Button variant="outline" size="sm" class="h-7 text-xs bg-background shrink-0" @click="fetchTrashedBanners">
            Thử Lại
          </Button>
        </AlertDescription>
      </Alert>

      <Card class="shadow-sm overflow-hidden">
        <CardHeader class="px-6 py-4 border-b border-border bg-muted/20">
          <div class="flex items-center justify-between">
            <CardTitle class="text-sm font-semibold text-foreground flex items-center gap-2">
              <Trash2 class="w-4 h-4 text-destructive" />
              <span>Thùng Rác Banner ({{ trashedBanners.length }})</span>
            </CardTitle>
          </div>
        </CardHeader>

        <CardContent class="p-0">
          <div class="overflow-x-auto">
            <Table>
              <TableHeader class="bg-muted/30">
                <TableRow>
                  <TableHead class="w-10">
                    <Checkbox
                      :checked="isAllCurrentSelected"
                      data-testid="select-all-trash-banners"
                      @update:checked="toggleSelectAllCurrent"
                    />
                  </TableHead>
                  <TableHead class="w-[120px] font-semibold text-xs">Ảnh Preview</TableHead>
                  <TableHead class="font-semibold text-xs">Tiêu Đề Chiến Dịch</TableHead>
                  <TableHead class="font-semibold text-xs">Vị Trí</TableHead>
                  <TableHead class="w-[220px] text-right font-semibold text-xs">Thao Tác</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                <TableRow v-if="trashedLoading && trashedBanners.length === 0">
                  <TableCell colspan="5" class="h-36 text-center text-muted-foreground text-xs">
                    <div class="flex flex-col items-center justify-center gap-2">
                      <Loader2 class="w-6 h-6 animate-spin text-primary" />
                      <span>Đang tải danh sách banner trong thùng rác...</span>
                    </div>
                  </TableCell>
                </TableRow>
                <TableRow v-else-if="!trashedLoading && trashedBanners.length === 0">
                  <TableCell colspan="5" class="h-36 text-center text-muted-foreground text-xs">
                    <div class="flex flex-col items-center justify-center gap-1.5 py-4">
                      <Trash2 class="w-8 h-8 text-muted-foreground/60" />
                      <p class="font-semibold text-foreground">Thùng rác trống</p>
                      <p class="text-[12px]">Không có banner nào đã bị xóa mềm.</p>
                    </div>
                  </TableCell>
                </TableRow>
                <TableRow v-for="b in trashedBanners" :key="b.id" class="hover:bg-muted/40">
                  <TableCell class="py-3">
                    <Checkbox
                      :checked="selectedBannerIds.includes(Number(b.id))"
                      :data-testid="`select-trash-banner-${b.id}`"
                      @update:checked="(val) => toggleBannerSelection(b, val)"
                    />
                  </TableCell>
                  <TableCell class="py-3">
                    <div class="relative w-24 h-14 rounded-lg overflow-hidden border border-border bg-muted/40">
                      <img :src="b.imageUrl" alt="Banner Preview" class="w-full h-full object-cover" loading="lazy" />
                    </div>
                  </TableCell>
                  <TableCell class="py-3 font-medium text-xs text-foreground">
                    {{ b.title }}
                  </TableCell>
                  <TableCell class="py-3 text-xs text-muted-foreground">
                    {{ getPositionLabel(b.position) }}
                  </TableCell>
                  <TableCell class="py-3 text-right">
                    <div class="flex items-center justify-end gap-1.5">
                      <Button
                        v-if="hasPermission('BANNER_CREATE_DELETE')"
                        size="sm"
                        variant="outline"
                        class="h-7 px-2 text-xs gap-1"
                        :disabled="isBulkMutating"
                        :data-testid="`btn-restore-banner-${b.id}`"
                        @click="handleRestoreBanner(b)"
                      >
                        <RotateCcw class="w-3.5 h-3.5" />
                        <span>Khôi phục</span>
                      </Button>
                      <Button
                        v-if="isSuperAdmin"
                        size="sm"
                        variant="destructive"
                        class="h-7 px-2 text-xs gap-1"
                        :disabled="isBulkMutating"
                        :data-testid="`btn-hard-delete-banner-${b.id}`"
                        @click="hardDeleteTarget = b"
                      >
                        <Trash2 class="w-3.5 h-3.5" />
                        <span>Xóa vĩnh viễn</span>
                      </Button>
                    </div>
                  </TableCell>
                </TableRow>
              </TableBody>
            </Table>
          </div>
        </CardContent>
      </Card>
    </template>

    <template v-else>

    <!-- Error State -->
    <Alert v-if="loadError" variant="destructive" class="py-3">
      <AlertTriangle class="w-4 h-4" />
      <AlertTitle class="text-xs font-semibold">Lỗi tải dữ liệu banner</AlertTitle>
      <AlertDescription class="text-xs flex items-center justify-between gap-4 mt-1">
        <span>{{ loadError }}</span>
        <Button variant="outline" size="sm" class="h-7 text-xs bg-background shrink-0" @click="fetchBanners">
          Thử Lại
        </Button>
      </AlertDescription>
    </Alert>

    <!-- Filter & Search Bar -->
    <Card class="shadow-sm">
      <CardContent class="p-3 sm:p-4 space-y-3">
        <div class="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3">
          <!-- Search input -->
          <div class="relative flex-1 sm:max-w-xs">
            <Search class="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <Input
              v-model="bannerSearchQuery"
              placeholder="Tìm theo tiêu đề, vị trí, liên kết..."
              class="h-8 text-xs pl-8 bg-background"
              data-testid="input-banner-search"
            />
            <button
              v-if="bannerSearchQuery"
              @click="bannerSearchQuery = ''"
              class="absolute right-2.5 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground text-xs"
              title="Xóa tìm kiếm"
            >
              <X class="w-3 h-3" />
            </button>
          </div>

          <!-- Status Filter Tabs -->
          <div class="flex flex-wrap items-center gap-2">
            <div class="flex items-center gap-1.5 text-xs text-muted-foreground font-medium">
              <Filter class="w-3.5 h-3.5" />
              <span>Trạng thái:</span>
            </div>
            <div class="flex flex-wrap gap-1.5">
              <Button
                v-for="f in [
                  { id: 'ALL', label: 'Tất Cả' },
                  { id: 'PENDING_APPROVAL', label: 'Chờ Duyệt' },
                  { id: 'ACTIVE', label: 'Đang Hiển Thị' },
                  { id: 'REJECTED', label: 'Bị Từ Chối' }
                ]"
                :key="f.id"
                size="sm"
                :variant="selectedStatusFilter === f.id ? 'default' : 'outline'"
                class="h-7 text-xs font-medium"
                @click="() => { selectedStatusFilter = f.id; fetchBanners(); }"
              >
                {{ f.label }}
              </Button>
            </div>
          </div>
        </div>
      </CardContent>
    </Card>

    <!-- Table Card -->
    <Card class="shadow-sm overflow-hidden">
      <CardHeader class="px-6 py-4 border-b border-border bg-muted/20">
        <div class="flex items-center justify-between">
          <CardTitle class="text-sm font-semibold text-foreground flex items-center gap-2">
            <span>Danh Sách Banner ({{ filteredBanners.length }})</span>
          </CardTitle>
          <Badge variant="outline" class="text-[12px] font-mono">
            Vị trí hiển thị chuẩn: HOMEPAGE_HERO
          </Badge>
        </div>
      </CardHeader>

      <CardContent class="p-0">
        <div class="overflow-x-auto">
          <Table>
            <TableHeader class="bg-muted/30">
              <TableRow>
                <TableHead class="w-10">
                  <Checkbox
                    :checked="isAllCurrentSelected"
                    data-testid="select-all-banners"
                    @update:checked="toggleSelectAllCurrent"
                  />
                </TableHead>
                <TableHead class="w-[120px] font-semibold text-xs">Ảnh Preview</TableHead>
                <TableHead class="font-semibold text-xs">Nhà Xe / Đơn Vị</TableHead>
                <TableHead class="font-semibold text-xs">Tiêu Đề Chiến Dịch</TableHead>
                <TableHead class="font-semibold text-xs">Vị Trí & Đường Dẫn</TableHead>
                <TableHead class="w-[120px] text-center font-semibold text-xs">Trạng Thái</TableHead>
                <TableHead class="w-[200px] text-right font-semibold text-xs">Thao Tác Quản Trị</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              <!-- Loading Skeleton -->
              <TableRow v-if="isLoading && banners.length === 0">
                <TableCell colspan="7" class="h-36 text-center text-muted-foreground text-xs">
                  <div class="flex flex-col items-center justify-center gap-2">
                    <Loader2 class="w-6 h-6 animate-spin text-primary" />
                    <span>Đang tải danh sách banner xác thực...</span>
                  </div>
                </TableCell>
              </TableRow>

              <!-- Empty State -->
              <TableRow v-else-if="!isLoading && filteredBanners.length === 0">
                <TableCell colspan="7" class="h-36 text-center text-muted-foreground text-xs">
                  <div class="flex flex-col items-center justify-center gap-1.5 py-4">
                    <ImageIcon class="w-8 h-8 text-muted-foreground/60" />
                    <p class="font-semibold text-foreground">Không có banner nào</p>
                    <p class="text-[12px]">Hệ thống chưa ghi nhận banner nào phù hợp với bộ lọc hiện tại.</p>
                  </div>
                </TableCell>
              </TableRow>

              <TableRow
                v-for="b in paginatedBanners"
                :key="b.id"
                class="hover:bg-muted/40 transition-colors"
                :data-testid="`banner-row-${b.id}`"
              >
                <TableCell class="py-3">
                  <Checkbox
                    :checked="selectedBannerIds.includes(Number(b.id))"
                    :data-testid="`select-banner-${b.id}`"
                    @update:checked="(val) => toggleBannerSelection(b, val)"
                  />
                </TableCell>
                <!-- Thumbnail -->
                <TableCell class="py-3">
                  <div class="relative w-24 h-14 rounded-lg overflow-hidden border border-border bg-muted/40 shadow-xs">
                    <img
                      :src="b.imageUrl"
                      alt="Banner Preview"
                      class="w-full h-full object-cover"
                      loading="lazy"
                    />
                  </div>
                </TableCell>

                <!-- Operator: D1-PRE-03 honest display without fabricated business names -->
                <TableCell class="py-3">
                  <div class="font-semibold text-xs text-foreground">
                    {{ b.operatorId ? `Nhà xe #${b.operatorId}` : 'VeloBus Platform (Banner Sàn)' }}
                  </div>
                  <div class="text-[11px] text-muted-foreground font-mono mt-0.5">
                    ID: BAN-{{ String(b.id).padStart(2, '0') }}
                  </div>
                </TableCell>

                <!-- Title & Meta -->
                <TableCell class="py-3">
                  <div class="font-medium text-xs text-foreground line-clamp-2 max-w-sm">
                    {{ b.title }}
                  </div>
                  <div v-if="b.rejectionReason" class="text-[12px] text-status-danger mt-1 flex items-center gap-1 font-medium">
                    <AlertTriangle class="w-3 h-3 shrink-0" />
                    <span>Lý do gỡ: {{ b.rejectionReason }}</span>
                  </div>
                </TableCell>

                <!-- Position & Target URL -->
                <TableCell class="py-3">
                  <div class="text-[12px] font-medium text-foreground">
                    {{ getPositionLabel(b.position) }}
                  </div>
                  <a
                    :href="b.targetUrl"
                    :title="b.targetUrl"
                    target="_blank"
                    rel="noopener noreferrer"
                    class="inline-flex items-center gap-1 text-[12px] font-mono text-primary hover:underline max-w-[200px] truncate mt-0.5"
                  >
                    <span class="truncate">{{ b.targetUrl }}</span>
                    <ExternalLink class="w-3 h-3 shrink-0" />
                  </a>
                </TableCell>

                <!-- Status Badge -->
                <TableCell class="py-3 text-center">
                  <span
                    class="inline-flex items-center px-2 py-0.5 rounded-full text-[12px] font-semibold border"
                    :class="getStatusBadgeVariant(b.status)"
                  >
                    {{ getStatusLabel(b.status) }}
                  </span>
                </TableCell>

                <!-- Actions -->
                <TableCell class="py-3 text-right">
                  <div class="flex items-center justify-end gap-1.5">
                    <!-- Approve Button -->
                    <Button
                      v-if="b.status !== 'ACTIVE' && hasPermission('BANNER_APPROVE_REJECT')"
                      type="button"
                      size="sm"
                      variant="outline"
                      :data-testid="`btn-approve-banner-${b.id}`"
                      class="h-7 px-2 text-xs text-status-success border-status-success/25 hover:bg-emerald-50 dark:hover:bg-emerald-950/30 gap-1 font-medium"
                      @click="confirmApproveBanner(b)"
                    >
                      <CheckCircle2 class="w-3.5 h-3.5" />
                      <span>Duyệt</span>
                    </Button>

                    <!-- Reject Button -->
                    <Button
                      v-if="b.status !== 'REJECTED' && hasPermission('BANNER_APPROVE_REJECT')"
                      type="button"
                      size="sm"
                      variant="outline"
                      class="h-7 px-2 text-xs text-status-danger border-status-danger/25 hover:bg-status-danger-bg gap-1 font-medium"
                      @click="confirmRejectBanner(b)"
                    >
                      <Ban class="w-3.5 h-3.5" />
                      <span>Gỡ</span>
                    </Button>

                    <!-- Edit Button -->
                    <Button
                      v-if="hasPermission('BANNER_CREATE_DELETE')"
                      type="button"
                      size="sm"
                      variant="outline"
                      :data-testid="`btn-edit-banner-${b.id}`"
                      class="h-7 px-2 text-xs gap-1 font-medium"
                      @click="openEditBannerModal(b)"
                    >
                      <Pencil class="w-3 h-3" />
                      <span>Sửa</span>
                    </Button>

                    <!-- Delete Button -->
                    <Button
                      v-if="hasPermission('BANNER_CREATE_DELETE')"
                      type="button"
                      size="sm"
                      variant="ghost"
                      :data-testid="`btn-delete-banner-${b.id}`"
                      class="h-7 px-2 text-xs text-destructive hover:bg-destructive/10 gap-1 font-medium"
                      @click="confirmDeleteBanner(b)"
                    >
                      <Trash2 class="w-3 h-3" />
                    </Button>
                  </div>
                </TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </div>

        <!-- Banner Pagination Toolbar -->
        <div
          v-if="filteredBanners.length > 0"
          class="p-3 border-t border-border bg-muted/10 flex flex-col sm:flex-row items-center justify-between gap-2 text-xs text-muted-foreground"
          data-testid="banners-pagination"
        >
          <div class="flex items-center gap-2">
            <span>
              Hiển thị 
              <strong class="text-foreground font-mono">
                {{ (bannerCurrentPage - 1) * bannerPageSize + 1 }} - {{ Math.min(bannerCurrentPage * bannerPageSize, filteredBanners.length) }}
              </strong> 
              trên tổng số <strong class="text-foreground font-mono">{{ filteredBanners.length }}</strong> banner
            </span>
            <div class="flex items-center gap-1.5 ml-2">
              <label for="banner-page-size" class="text-xs">Mỗi trang:</label>
              <select
                id="banner-page-size"
                v-model.number="bannerPageSize"
                class="h-7 px-1.5 text-xs rounded border border-input bg-background text-foreground focus:outline-none"
              >
                <option :value="10">10</option>
                <option :value="25">25</option>
                <option :value="50">50</option>
              </select>
            </div>
          </div>

          <div class="flex items-center gap-1">
            <Button
              size="sm"
              variant="outline"
              class="h-7 text-xs"
              :disabled="bannerCurrentPage <= 1"
              @click="bannerCurrentPage--"
              data-testid="btn-banner-prev-page"
            >
              <ChevronLeft class="w-3.5 h-3.5 mr-0.5" /> Trước
            </Button>

            <span class="px-2 font-mono font-semibold text-foreground text-xs">
              {{ bannerCurrentPage }} / {{ bannerTotalPages }}
            </span>

            <Button
              size="sm"
              variant="outline"
              class="h-7 text-xs"
              :disabled="bannerCurrentPage >= bannerTotalPages"
              @click="bannerCurrentPage++"
              data-testid="btn-banner-next-page"
            >
              Sau <ChevronRight class="w-3.5 h-3.5 ml-0.5" />
            </Button>
          </div>
        </div>
      </CardContent>
    </Card>
    </template>

    <!-- Dialog: Create / Edit Banner -->
    <Dialog :open="isFormModalOpen" @update:open="val => { if (!val && !isSubmitting) closeFormModal() }">
      <DialogContent class="sm:max-w-[500px]">
        <DialogHeader>
          <DialogTitle class="text-base font-bold text-foreground flex items-center gap-2">
            <ImageIcon class="w-5 h-5 text-primary" />
            <span>{{ editingBanner ? `Chỉnh Sửa Banner #${editingBanner.id}` : 'Tạo Banner Truyền Thông Sàn' }}</span>
          </DialogTitle>
          <DialogDescription class="text-xs text-muted-foreground">
            Thiết lập tiêu đề chiến dịch, vị trí hiển thị, hình ảnh quảng cáo và liên kết điều hướng an toàn.
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="formError" variant="destructive" class="py-2.5">
          <AlertTriangle class="w-4 h-4" />
          <AlertTitle class="text-xs font-semibold">Lỗi dữ liệu</AlertTitle>
          <AlertDescription class="text-xs">{{ formError }}</AlertDescription>
        </Alert>

        <div class="space-y-4 py-2">
          <!-- Title -->
          <div class="space-y-1.5">
            <label for="banner-title" class="block text-xs font-semibold text-foreground">
              Tiêu đề chiến dịch quảng cáo <span class="text-destructive">*</span>
            </label>
            <Input
              id="banner-title"
              v-model="bannerForm.title"
              data-testid="input-banner-title"
              placeholder="VD: Ưu đãi đặt vé Tết Nguyên Đán 2027..."
              class="h-9 text-xs"
            />
          </div>

          <!-- Position Selection (D1-PRE-03) -->
          <div class="space-y-1.5">
            <label for="banner-position" class="block text-xs font-semibold text-foreground">
              Vị trí hiển thị <span class="text-destructive">*</span>
            </label>
            <select
              id="banner-position"
              v-model="bannerForm.position"
              class="w-full h-9 px-3 rounded-lg border border-input bg-background text-xs text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
            >
              <option v-for="p in BANNER_POSITIONS" :key="p.value" :value="p.value">
                {{ p.label }}
              </option>
            </select>
          </div>

          <!-- Target URL -->
          <div class="space-y-1.5">
            <label for="banner-target" class="block text-xs font-semibold text-foreground">
              Đường dẫn đích (URL) <span class="text-destructive">*</span>
            </label>
            <Input
              id="banner-target"
              v-model="bannerForm.targetUrl"
              data-testid="input-banner-target"
              placeholder="https://velobus.vn/search"
              class="h-9 text-xs font-mono"
            />
          </div>

          <!-- Image Upload / URL -->
          <div class="space-y-1.5">
            <label class="block text-xs font-semibold text-foreground">
              Hình ảnh Banner (Tỷ lệ 16:9) <span class="text-destructive">*</span>
            </label>
            <FirebaseUploader
              ref="uploaderRef"
              v-model="bannerForm.imageUrl"
              folder="banners"
              label="Chọn hoặc kéo thả ảnh banner tải lên Cloud"
            />
            <div class="pt-1.5">
              <label for="banner-image-url" class="block text-[12px] text-muted-foreground font-medium">Hoặc nhập trực tiếp URL ảnh:</label>
              <Input
                id="banner-image-url"
                v-model="bannerForm.imageUrl"
                data-testid="input-banner-image"
                placeholder="https://images.unsplash.com/..."
                class="h-8 text-xs font-mono mt-1"
              />
            </div>
          </div>
        </div>

        <DialogFooter class="gap-2 sm:gap-0">
          <Button
            type="button"
            variant="outline"
            size="sm"
            class="text-xs"
            :disabled="isSubmitting"
            @click="closeFormModal"
          >
            Hủy Bỏ
          </Button>
          <Button
            type="button"
            size="sm"
            data-testid="btn-save-banner"
            class="text-xs font-semibold"
            :disabled="isSubmitting"
            @click="handleSaveBanner"
          >
            <Loader2 v-if="isSubmitting" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>{{ editingBanner ? 'Lưu Cập Nhật' : 'Đăng Banner Sàn' }}</span>
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- AlertDialog: Approve Confirmation -->
    <AlertDialog :open="approveDialogState.isOpen" @update:open="val => { if (!val && !approveDialogState.isProcessing) approveDialogState.isOpen = false }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="text-sm font-bold flex items-center gap-2">
            <CheckCircle2 class="w-4 h-4 text-status-success" />
            <span>Xác Nhận Phê Duyệt Banner</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs text-muted-foreground">
            Banner "{{ approveDialogState.banner?.title }}" sẽ được kích hoạt trạng thái Đang Hiển Thị và xuất hiện công khai trên sàn VeloBus.
          </AlertDialogDescription>
        </AlertDialogHeader>

        <Alert v-if="approveDialogState.error" variant="destructive" class="py-2">
          <AlertDescription class="text-xs">{{ approveDialogState.error }}</AlertDescription>
        </Alert>

        <AlertDialogFooter>
          <AlertDialogCancel size="sm" class="text-xs" :disabled="approveDialogState.isProcessing">Hủy</AlertDialogCancel>
          <AlertDialogAction
            size="sm"
            class="text-xs font-semibold"
            :disabled="approveDialogState.isProcessing"
            @click.prevent="executeApproveBanner"
          >
            <Loader2 v-if="approveDialogState.isProcessing" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Phê Duyệt Hiển Thị</span>
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Dialog: Reject with Reason -->
    <Dialog :open="rejectDialogState.isOpen" @update:open="val => { if (!val && !rejectDialogState.isProcessing) rejectDialogState.isOpen = false }">
      <DialogContent class="sm:max-w-[450px]">
        <DialogHeader>
          <DialogTitle class="text-sm font-bold flex items-center gap-2 text-status-danger">
            <Ban class="w-4 h-4" />
            <span>Từ Chối & Gỡ Bỏ Banner</span>
          </DialogTitle>
          <DialogDescription class="text-xs text-muted-foreground">
            Vui lòng nhập lý do từ chối để phản hồi chính thức cho đối tác nhà xe quản lý banner này.
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="rejectDialogState.error" variant="destructive" class="py-2">
          <AlertDescription class="text-xs">{{ rejectDialogState.error }}</AlertDescription>
        </Alert>

        <div class="space-y-1.5 py-2">
          <label for="reject-reason" class="block text-xs font-semibold text-foreground">Lý do từ chối <span class="text-destructive">*</span></label>
          <Input
            id="reject-reason"
            v-model="rejectDialogState.reason"
            placeholder="VD: Kích thước ảnh không đúng tỷ lệ 16:9, hình ảnh mờ..."
            class="h-9 text-xs"
          />
        </div>

        <DialogFooter>
          <Button
            type="button"
            variant="outline"
            size="sm"
            class="text-xs"
            :disabled="rejectDialogState.isProcessing"
            @click="rejectDialogState.isOpen = false"
          >
            Hủy Bỏ
          </Button>
          <Button
            type="button"
            size="sm"
            variant="destructive"
            class="text-xs font-semibold"
            :disabled="rejectDialogState.isProcessing"
            @click="executeRejectBanner"
          >
            <Loader2 v-if="rejectDialogState.isProcessing" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Xác Nhận Từ Chối</span>
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- AlertDialog: Delete Confirmation -->
    <AlertDialog :open="deleteDialogState.isOpen" @update:open="val => { if (!val && !deleteDialogState.isProcessing) deleteDialogState.isOpen = false }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="text-sm font-bold flex items-center gap-2 text-destructive">
            <Trash2 class="w-4 h-4" />
            <span>Xóa Vĩnh Viễn Banner</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs text-muted-foreground">
            Hành động này không thể hoàn tác. Banner "{{ deleteDialogState.banner?.title }}" sẽ bị gỡ bỏ hoàn toàn khỏi cơ sở dữ liệu sàn.
          </AlertDialogDescription>
        </AlertDialogHeader>

        <Alert v-if="deleteDialogState.error" variant="destructive" class="py-2">
          <AlertDescription class="text-xs">{{ deleteDialogState.error }}</AlertDescription>
        </Alert>

        <AlertDialogFooter>
          <AlertDialogCancel size="sm" class="text-xs" :disabled="deleteDialogState.isProcessing">Hủy</AlertDialogCancel>
          <AlertDialogAction
            size="sm"
            variant="destructive"
            class="text-xs font-semibold"
            :disabled="deleteDialogState.isProcessing"
            @click.prevent="executeDeleteBanner"
          >
            <Loader2 v-if="deleteDialogState.isProcessing" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Xóa Banner</span>
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Reject Dialog -->
    <Dialog :open="bulkRejectDialog.isOpen" @update:open="(v) => !v && (bulkRejectDialog.isOpen = false)">
      <DialogContent class="sm:max-w-[450px]">
        <DialogHeader>
          <DialogTitle class="text-sm font-bold flex items-center gap-2 text-status-danger">
            <Ban class="w-4 h-4" />
            <span>Từ Chối Hàng Loạt Banner ({{ selectedBannerIds.length }})</span>
          </DialogTitle>
          <DialogDescription class="text-xs text-muted-foreground">
            Nhập lý do từ chối áp dụng cho các banner đã chọn.
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="bulkRejectDialog.error" variant="destructive" class="py-2">
          <AlertDescription class="text-xs">{{ bulkRejectDialog.error }}</AlertDescription>
        </Alert>

        <div class="space-y-1.5 py-2">
          <label class="block text-xs font-semibold text-foreground">Lý do từ chối <span class="text-destructive">*</span></label>
          <Input
            v-model="bulkRejectDialog.reason"
            placeholder="VD: Hình ảnh không đạt chuẩn..."
            class="h-9 text-xs"
            data-testid="input-bulk-banner-reject-reason"
          />
        </div>

        <DialogFooter>
          <Button type="button" variant="outline" size="sm" class="text-xs" :disabled="isBulkMutating" @click="bulkRejectDialog.isOpen = false">
            Hủy Bỏ
          </Button>
          <Button
            type="button"
            size="sm"
            variant="destructive"
            class="text-xs font-semibold"
            :disabled="isBulkMutating"
            data-testid="btn-confirm-bulk-reject-banners"
            @click="executeBulkRejectBanners"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Xác Nhận Từ Chối</span>
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- Bulk Soft Delete AlertDialog -->
    <AlertDialog :open="isBulkSoftDeleteOpen" @update:open="(v) => !v && (isBulkSoftDeleteOpen = false)">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="text-sm font-bold flex items-center gap-2 text-destructive">
            <Trash2 class="w-4 h-4" />
            <span>Chuyển {{ selectedBannerIds.length }} Banner Vào Thùng Rác?</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs text-muted-foreground">
            Các banner được chọn sẽ bị xóa mềm và có thể khôi phục lại từ tab Thùng rác.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel size="sm" class="text-xs" :disabled="isBulkMutating">Hủy</AlertDialogCancel>
          <AlertDialogAction
            size="sm"
            variant="destructive"
            class="text-xs font-semibold"
            :disabled="isBulkMutating"
            @click.prevent="executeBulkSoftDeleteBanners"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Xác Nhận</span>
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Single Hard Delete AlertDialog (Super Admin Only) -->
    <AlertDialog :open="!!hardDeleteTarget" @update:open="(v) => !v && (hardDeleteTarget = null)">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="text-sm font-bold flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-4 h-4" />
            <span>Xóa Vĩnh Viễn Banner</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-1">
            <p>Bạn có chắc chắn muốn xóa vĩnh viễn banner <strong>{{ hardDeleteTarget?.title }}</strong>?</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel size="sm" class="text-xs" :disabled="isBulkMutating">Hủy</AlertDialogCancel>
          <AlertDialogAction
            size="sm"
            variant="destructive"
            class="text-xs font-semibold"
            :disabled="isBulkMutating"
            data-testid="confirm-hard-delete-banner"
            @click.prevent="executeHardDeleteBanner"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Xóa Vĩnh Viễn</span>
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Hard Delete AlertDialog (Super Admin Only) -->
    <AlertDialog :open="isBulkHardDeleteOpen" @update:open="(v) => !v && (isBulkHardDeleteOpen = false)">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="text-sm font-bold flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-4 h-4" />
            <span>Xóa Vĩnh Viễn {{ selectedBannerIds.length }} Banner?</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-1">
            <p>Dữ liệu của các banner được chọn sẽ bị xóa hoàn toàn khỏi cơ sở dữ liệu.</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel size="sm" class="text-xs" :disabled="isBulkMutating">Hủy</AlertDialogCancel>
          <AlertDialogAction
            size="sm"
            variant="destructive"
            class="text-xs font-semibold"
            :disabled="isBulkMutating"
            data-testid="confirm-bulk-hard-delete-banners"
            @click.prevent="executeBulkHardDeleteBanners"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Xóa Vĩnh Viễn</span>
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
