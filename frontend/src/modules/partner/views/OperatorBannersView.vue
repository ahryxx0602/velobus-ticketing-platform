<script setup>
import { ref, computed, onMounted } from 'vue'
import { isOperatorNotFoundError } from '../composables/useOperatorProfileGuard'
import OperatorProfileMissingAlert from '../components/OperatorProfileMissingAlert.vue'
import { toast } from 'vue-sonner'

const missingOperatorProfile = ref(false)
import {
  Image as ImageIcon,
  Plus,
  ExternalLink,
  CheckCircle2,
  AlertCircle,
  AlertTriangle,
  RefreshCw,
  Loader2,
  Sparkles,
  Trash2,
  RotateCcw,
  Archive
} from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Checkbox } from '@/components/ui/checkbox'
import BulkActionBar from '@/shared/components/BulkActionBar.vue'
import BulkResultDialog from '@/shared/components/BulkResultDialog.vue'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card'
import { Badge } from '@/components/ui/badge'
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
  SheetDescription,
  SheetFooter
} from '@/components/ui/sheet'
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
import { partnerApi } from '@/modules/partner/api'

// Banners List state
const banners = ref([])
const trashedBanners = ref([])
const bannerViewMode = ref('ACTIVE')
const selectedBannerIds = ref([])
const isLoading = ref(false)
const loadError = ref('')
const isSubmitting = ref(false)
const isBulkActionLoading = ref(false)
const bannerError = ref('')

// Bulk Result Dialog state
const isBulkResultOpen = ref(false)
const bulkResultTitle = ref('Kết quả xử lý hàng loạt')
const bulkResultData = ref(null)

const uploaderRef = ref(null)

const BANNER_POSITIONS = [
  { value: 'HOMEPAGE_HERO', label: 'Hero Carousel (Đầu trang chủ)' },
  { value: 'HOMEPAGE_BANNER', label: 'Banner Thân Trang (Giữa trang chủ)' },
  { value: 'SEARCH_SIDEBAR', label: 'Cột Bên Tìm Kiếm (Trang tìm vé)' }
]

// D1-PRE-01: Remove all fallback mock banners. Authoritative API only.
async function fetchMyBanners() {
  isLoading.value = true
  loadError.value = ''
  try {
    const res = await partnerApi.getMyBanners()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (!Array.isArray(data)) {
      throw new Error('Dữ liệu phản hồi từ máy chủ không hợp lệ.')
    }
    banners.value = data
    selectedBannerIds.value = []
  } catch (err) {
    if (isOperatorNotFoundError(err)) {
      missingOperatorProfile.value = true
      loadError.value = 'Tài khoản chưa có hồ sơ Nhà xe.'
      banners.value = []
      return
    }
    const status = err?.response?.status
    if (status === 401 || status === 403) {
      loadError.value = 'Truy cập bị từ chối: Vui lòng đăng nhập với tư cách Đối Tác Nhà Xe (OPERATOR).'
    } else {
      loadError.value = err?.response?.data?.message || err?.message || 'Không thể kết nối máy chủ để tải danh sách banner.'
    }
    banners.value = []
  } finally {
    isLoading.value = false
  }
}

async function fetchTrashedBanners() {
  isLoading.value = true
  loadError.value = ''
  try {
    const res = await partnerApi.getTrashedBanners()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (!Array.isArray(data)) {
      throw new Error('Dữ liệu thùng rác từ máy chủ không hợp lệ.')
    }
    trashedBanners.value = data
    selectedBannerIds.value = []
  } catch (err) {
    if (isOperatorNotFoundError(err)) {
      missingOperatorProfile.value = true
      loadError.value = 'Tài khoản chưa có hồ sơ Nhà xe.'
      trashedBanners.value = []
      return
    }
    loadError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách thùng rác banner.'
    trashedBanners.value = []
  } finally {
    isLoading.value = false
  }
}

function switchBannerViewMode(mode) {
  if (bannerViewMode.value === mode) return
  bannerViewMode.value = mode
  selectedBannerIds.value = []
  if (mode === 'TRASH') {
    fetchTrashedBanners()
  } else {
    fetchMyBanners()
  }
}

const currentBannersList = computed(() =>
  bannerViewMode.value === 'TRASH' ? trashedBanners.value : banners.value
)

const isAllBannersSelected = computed(() => {
  const list = currentBannersList.value
  return list.length > 0 && list.every(b => selectedBannerIds.value.includes(b.id))
})

function toggleSelectAllBanners(checked) {
  if (checked) {
    selectedBannerIds.value = currentBannersList.value.map(b => b.id)
  } else {
    selectedBannerIds.value = []
  }
}

function toggleBannerSelection(id, checked) {
  if (checked) {
    if (!selectedBannerIds.value.includes(id)) {
      selectedBannerIds.value = [...selectedBannerIds.value, id]
    }
  } else {
    selectedBannerIds.value = selectedBannerIds.value.filter(item => item !== id)
  }
}

function showBulkResult(title, res) {
  const data = res?.data?.data !== undefined ? res.data.data : res?.data
  if (data && typeof data === 'object') {
    bulkResultTitle.value = title
    bulkResultData.value = data
    isBulkResultOpen.value = true
  }
}

async function handleSoftDeleteBanner(banner) {
  if (!banner?.id) return
  try {
    await partnerApi.deleteBanner(banner.id)
    toast.success(`Đã chuyển banner "${banner.title}" vào thùng rác`)
    await fetchMyBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể chuyển banner vào thùng rác')
  }
}

async function handleBulkSoftDeleteBanners() {
  if (selectedBannerIds.value.length === 0 || isBulkActionLoading.value) return
  isBulkActionLoading.value = true
  try {
    const res = await partnerApi.bulkSoftDeleteBanners(selectedBannerIds.value)
    showBulkResult('Kết quả chuyển banner vào thùng rác', res)
    await fetchMyBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi chuyển banner vào thùng rác')
  } finally {
    isBulkActionLoading.value = false
  }
}

async function handleRestoreBanner(banner) {
  if (!banner?.id) return
  try {
    await partnerApi.restoreBanner(banner.id)
    toast.success(`Đã khôi phục banner "${banner.title}"`)
    await fetchTrashedBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Không thể khôi phục banner')
  }
}

async function handleBulkRestoreBanners() {
  if (selectedBannerIds.value.length === 0 || isBulkActionLoading.value) return
  isBulkActionLoading.value = true
  try {
    const res = await partnerApi.bulkRestoreBanners(selectedBannerIds.value)
    showBulkResult('Kết quả khôi phục banner hàng loạt', res)
    await fetchTrashedBanners()
  } catch (err) {
    toast.error(err?.response?.data?.message || err?.message || 'Lỗi khi khôi phục banner hàng loạt')
  } finally {
    isBulkActionLoading.value = false
  }
}

onMounted(() => {
  fetchMyBanners()
})

// Registration Sheet State
const isSheetOpen = ref(false)
const bannerForm = ref({
  title: '',
  targetUrl: '',
  imageUrl: '',
  position: 'HOMEPAGE_HERO'
})

function openRegisterSheet() {
  bannerError.value = ''
  // D1-PRE-01: No default sample Unsplash image or fabricated URLs
  bannerForm.value = {
    title: '',
    targetUrl: '',
    imageUrl: '',
    position: 'HOMEPAGE_HERO'
  }
  isSheetOpen.value = true
}

function closeRegisterSheet() {
  if (isSubmitting.value) return
  isSheetOpen.value = false
  bannerError.value = ''
}

// D1-PRE-02: Authoritative registration without fabricated records
async function handleRegisterBanner() {
  bannerError.value = ''

  if (uploaderRef.value?.uploading) {
    bannerError.value = 'Tệp ảnh đang được tải lên. Vui lòng chờ hoàn tất trước khi gửi duyệt.'
    return
  }

  if (!bannerForm.value.title.trim()) {
    bannerError.value = 'Vui lòng nhập tiêu đề thông điệp banner.'
    return
  }

  if (!bannerForm.value.imageUrl.trim()) {
    bannerError.value = 'Vui lòng tải lên ảnh hoặc nhập URL hình ảnh banner.'
    return
  }

  if (!bannerForm.value.targetUrl.trim() || !bannerForm.value.targetUrl.startsWith('https://')) {
    bannerError.value = 'Đường dẫn liên kết phải bắt đầu bằng giao thức an toàn https://'
    return
  }

  isSubmitting.value = true
  try {
    const payload = {
      title: bannerForm.value.title.trim(),
      imageUrl: bannerForm.value.imageUrl.trim(),
      targetUrl: bannerForm.value.targetUrl.trim(),
      position: bannerForm.value.position
    }

    await partnerApi.createBanner(payload)
    toast.success('Đã gửi đăng ký banner quảng cáo lên Ban Quản Trị sàn thành công!')
    isSheetOpen.value = false
    await fetchMyBanners()
  } catch (err) {
    bannerError.value = err?.response?.data?.message || err?.message || 'Có lỗi khi gửi yêu cầu đăng ký banner.'
    toast.error(bannerError.value)
    // Retain form inputs and open sheet on failure
  } finally {
    isSubmitting.value = false
  }
}

function getStatusBadgeClass(status) {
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
      return 'Đã Phê Duyệt'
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

function formatDate(isoStr) {
  if (!isoStr) return '—'
  try {
    const d = new Date(isoStr)
    return d.toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' })
  } catch {
    return isoStr
  }
}
</script>

<template>
  <div class="space-y-6">
    <OperatorProfileMissingAlert v-if="missingOperatorProfile" />
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl sm:text-[28px] font-extrabold tracking-[-0.03em] text-foreground flex items-center gap-2">
          <ImageIcon class="w-6 h-6 text-primary" />
          <span>Banner & Chiến Dịch Quảng Cáo Sàn</span>
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Đăng ký banner quảng cáo của nhà xe để hiển thị nổi bật trên Hero Carousel và các vị trí truyền thông của sàn VeloBus.
        </p>
      </div>

      <div class="flex items-center gap-2">
        <Button
          variant="outline"
          size="sm"
          class="h-9 gap-1.5"
          :disabled="isLoading"
          @click="bannerViewMode === 'TRASH' ? fetchTrashedBanners() : fetchMyBanners()"
        >
          <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': isLoading }" />
          <span>Làm mới</span>
        </Button>

        <Button
          type="button"
          data-testid="btn-add-banner"
          size="sm"
          class="h-9 gap-1.5 font-semibold"
          @click="openRegisterSheet"
        >
          <Plus class="w-4 h-4" />
          <span>Đăng Ký Banner Mới</span>
        </Button>
      </div>
    </div>

    <!-- Error State -->
    <Alert v-if="loadError" variant="destructive" class="py-3">
      <AlertTriangle class="w-4 h-4" />
      <AlertTitle class="text-xs font-semibold">Lỗi tải dữ liệu banner nhà xe</AlertTitle>
      <AlertDescription class="text-xs flex items-center justify-between gap-4 mt-1">
        <span>{{ loadError }}</span>
        <Button variant="outline" size="sm" class="h-7 text-xs bg-background shrink-0" @click="bannerViewMode === 'TRASH' ? fetchTrashedBanners() : fetchMyBanners()">
          Thử Lại
        </Button>
      </AlertDescription>
    </Alert>

    <!-- Active vs Trash Toggle -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div class="inline-flex items-center rounded-lg border border-border bg-muted/40 p-1">
        <Button
          type="button"
          size="sm"
          :variant="bannerViewMode === 'ACTIVE' ? 'default' : 'ghost'"
          class="h-7 px-3 text-xs"
          data-testid="banners-view-active"
          @click="switchBannerViewMode('ACTIVE')"
        >
          Đang hoạt động
        </Button>
        <Button
          type="button"
          size="sm"
          :variant="bannerViewMode === 'TRASH' ? 'default' : 'ghost'"
          class="h-7 px-3 text-xs gap-1.5"
          data-testid="banners-view-trash"
          @click="switchBannerViewMode('TRASH')"
        >
          <Archive class="w-3.5 h-3.5" />
          <span>Thùng rác</span>
        </Button>
      </div>
    </div>

    <!-- Bulk Action Bar -->
    <BulkActionBar
      :selected-count="selectedBannerIds.length"
      item-label="banner"
      @clear="selectedBannerIds = []"
    >
      <template v-if="bannerViewMode === 'ACTIVE'">
        <Button
          size="sm"
          variant="destructive"
          class="h-7 text-xs gap-1"
          :disabled="isBulkActionLoading"
          data-testid="btn-bulk-banners-soft-delete"
          @click="handleBulkSoftDeleteBanners"
        >
          <Trash2 class="w-3.5 h-3.5" /> Chuyển vào thùng rác
        </Button>
      </template>
      <template v-else>
        <Button
          size="sm"
          variant="default"
          class="h-7 text-xs gap-1"
          :disabled="isBulkActionLoading"
          data-testid="btn-bulk-banners-restore"
          @click="handleBulkRestoreBanners"
        >
          <RotateCcw class="w-3.5 h-3.5" /> Khôi phục hàng loạt
        </Button>
      </template>
    </BulkActionBar>

    <!-- Table Card -->
    <Card class="shadow-sm overflow-hidden">
      <CardHeader class="px-6 py-4 border-b border-border bg-muted/20">
        <div class="flex items-center justify-between">
          <CardTitle class="text-sm font-semibold text-foreground flex items-center gap-2">
            <span>
              {{ bannerViewMode === 'TRASH' ? 'Thùng Rác Banner' : 'Danh Sách Banner Của Nhà Xe' }} ({{ currentBannersList.length }})
            </span>
          </CardTitle>
          <Badge variant="outline" class="text-[12px] font-mono">
            Vị trí hiển thị: Toàn sàn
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
                    :model-value="isAllBannersSelected"
                    aria-label="Chọn tất cả banner"
                    @update:model-value="toggleSelectAllBanners"
                  />
                </TableHead>
                <TableHead class="w-[120px] font-semibold text-xs">Ảnh Xem Trước</TableHead>
                <TableHead class="font-semibold text-xs">Tiêu Đề Banner</TableHead>
                <TableHead class="font-semibold text-xs">Vị Trí Hiển Thị</TableHead>
                <TableHead class="font-semibold text-xs">Đường Dẫn Đích</TableHead>
                <TableHead class="w-[130px] font-semibold text-xs">Ngày Tạo</TableHead>
                <TableHead class="w-[120px] text-center font-semibold text-xs">Trạng Thái</TableHead>
                <TableHead class="w-[130px] text-right font-semibold text-xs">Thao Tác</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              <!-- Loading Skeleton -->
              <TableRow v-if="isLoading && currentBannersList.length === 0">
                <TableCell colspan="8" class="h-36 text-center text-muted-foreground text-xs">
                  <div class="flex flex-col items-center justify-center gap-2">
                    <Loader2 class="w-6 h-6 animate-spin text-primary" />
                    <span>Đang tải danh sách banner nhà xe...</span>
                  </div>
                </TableCell>
              </TableRow>

              <!-- Empty State -->
              <TableRow v-else-if="!isLoading && currentBannersList.length === 0">
                <TableCell colspan="8" class="h-36 text-center text-muted-foreground text-xs">
                  <div class="flex flex-col items-center justify-center gap-1.5 py-4">
                    <ImageIcon class="w-8 h-8 text-muted-foreground/60" />
                    <p class="font-semibold text-foreground">
                      {{ bannerViewMode === 'TRASH' ? 'Thùng rác banner trống' : 'Chưa có banner quảng cáo nào' }}
                    </p>
                    <p class="text-[12px]">
                      {{ bannerViewMode === 'TRASH'
                        ? 'Không có banner nào trong thùng rác.'
                        : 'Bấm nút "Đăng Ký Banner Mới" để tạo chiến dịch quảng cáo đầu tiên.' }}
                    </p>
                  </div>
                </TableCell>
              </TableRow>

              <TableRow
                v-for="b in currentBannersList"
                :key="b.id"
                class="hover:bg-muted/40 transition-colors"
              >
                <TableCell class="py-3">
                  <Checkbox
                    :model-value="selectedBannerIds.includes(b.id)"
                    :aria-label="`Chọn banner ${b.title}`"
                    @update:model-value="val => toggleBannerSelection(b.id, val)"
                  />
                </TableCell>
                <!-- Thumbnail -->
                <TableCell class="py-3">
                  <div class="relative w-24 h-14 rounded-lg overflow-hidden border border-border bg-muted/40 shadow-xs">
                    <img
                      :src="b.imageUrl"
                      alt="Banner preview"
                      class="w-full h-full object-cover"
                      loading="lazy"
                    />
                  </div>
                </TableCell>

                <!-- Title & Rejection Reason -->
                <TableCell class="py-3">
                  <div class="font-semibold text-xs text-foreground line-clamp-2 max-w-sm">
                    {{ b.title }}
                  </div>
                  <div v-if="b.rejectionReason" class="text-[12px] text-status-danger mt-1 flex items-center gap-1 font-medium">
                    <AlertCircle class="w-3.5 h-3.5 shrink-0" />
                    <span>Lý do từ chối: {{ b.rejectionReason }}</span>
                  </div>
                </TableCell>

                <!-- Position -->
                <TableCell class="py-3 text-xs text-muted-foreground">
                  {{ getPositionLabel(b.position) }}
                </TableCell>

                <!-- Target URL -->
                <TableCell class="py-3">
                  <a
                    :href="b.targetUrl"
                    :title="b.targetUrl"
                    target="_blank"
                    rel="noopener noreferrer"
                    class="inline-flex items-center gap-1 text-[12px] font-mono text-primary hover:underline max-w-[220px] truncate"
                  >
                    <span class="truncate">{{ b.targetUrl }}</span>
                    <ExternalLink class="w-3 h-3 shrink-0" />
                  </a>
                </TableCell>

                <!-- Date -->
                <TableCell class="py-3 text-xs text-muted-foreground">
                  {{ formatDate(b.createdAt) }}
                </TableCell>

                <!-- Status Badge -->
                <TableCell class="py-3 text-center">
                  <span
                    class="inline-flex items-center px-2 py-0.5 rounded-full text-[12px] font-semibold border"
                    :class="getStatusBadgeClass(b.status)"
                  >
                    {{ getStatusLabel(b.status) }}
                  </span>
                </TableCell>

                <!-- Actions -->
                <TableCell class="py-3 text-right">
                  <Button
                    v-if="bannerViewMode === 'ACTIVE'"
                    variant="ghost"
                    size="sm"
                    class="h-7 px-2 text-xs text-destructive hover:text-destructive hover:bg-destructive/10"
                    title="Chuyển vào thùng rác"
                    @click="handleSoftDeleteBanner(b)"
                  >
                    <Trash2 class="w-3.5 h-3.5 mr-1" /> Xóa tạm
                  </Button>
                  <Button
                    v-else
                    variant="outline"
                    size="sm"
                    class="h-7 px-2 text-xs text-primary border-primary/30 hover:bg-primary/10"
                    @click="handleRestoreBanner(b)"
                  >
                    <RotateCcw class="w-3.5 h-3.5 mr-1" /> Khôi phục
                  </Button>
                </TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </div>
      </CardContent>
    </Card>

    <!-- Right-Side Sheet (520px) Đăng Ký Banner Mới -->
    <Sheet :open="isSheetOpen" @update:open="val => { if (!val && !isSubmitting) closeRegisterSheet() }">
      <SheetContent side="right" class="w-full sm:max-w-[520px] flex flex-col justify-between p-6">
        <div>
          <SheetHeader class="space-y-1 pb-4 border-b border-border text-left">
            <SheetTitle class="text-base font-bold text-foreground flex items-center gap-2">
              <ImageIcon class="w-5 h-5 text-primary" />
              <span>Đăng Ký Banner Quảng Cáo Mới</span>
            </SheetTitle>
            <SheetDescription class="text-xs text-muted-foreground">
              Yêu cầu hình ảnh tỷ lệ chuẩn 16:9, độ phân giải sắc nét và không chứa nội dung vi phạm quy định sàn.
            </SheetDescription>
          </SheetHeader>

          <Alert v-if="bannerError" variant="destructive" class="my-4 py-2.5">
            <AlertTriangle class="w-4 h-4" />
            <AlertTitle class="text-xs font-semibold">Lỗi dữ liệu</AlertTitle>
            <AlertDescription class="text-xs">{{ bannerError }}</AlertDescription>
          </Alert>

          <div class="space-y-4 py-4 text-left">
            <!-- Title -->
            <div class="space-y-1.5">
              <label for="op-banner-title" class="block text-xs font-semibold text-foreground">
                Tiêu đề thông điệp banner <span class="text-destructive">*</span>
              </label>
              <Input
                id="op-banner-title"
                v-model="bannerForm.title"
                data-testid="input-banner-title"
                placeholder="Ví dụ: Khuyến mãi vé xe Tết 2027..."
                class="h-9 text-xs"
              />
            </div>

            <!-- Position Selection (D1-PRE-03) -->
            <div class="space-y-1.5">
              <label for="op-banner-position" class="block text-xs font-semibold text-foreground">
                Vị trí hiển thị mong muốn <span class="text-destructive">*</span>
              </label>
              <select
                id="op-banner-position"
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
              <label for="op-banner-target" class="block text-xs font-semibold text-foreground">
                Đường dẫn đích khi khách bấm vào banner <span class="text-destructive">*</span>
              </label>
              <Input
                id="op-banner-target"
                v-model="bannerForm.targetUrl"
                data-testid="input-banner-target"
                placeholder="https://velobus.vn/search?from=HN-GP..."
                class="h-9 text-xs font-mono"
              />
            </div>

            <!-- Image Upload -->
            <div class="space-y-1.5">
              <label class="block text-xs font-semibold text-foreground">
                Hình ảnh banner (Tỷ lệ 16:9) <span class="text-destructive">*</span>
              </label>
              <FirebaseUploader
                ref="uploaderRef"
                v-model="bannerForm.imageUrl"
                folder="banners"
                label="Chọn hoặc kéo thả ảnh tải lên Cloud CDN"
              />
              <div class="pt-1.5">
                <label for="op-banner-image" class="block text-[12px] text-muted-foreground font-medium">Hoặc dán trực tiếp URL ảnh:</label>
                <Input
                  id="op-banner-image"
                  v-model="bannerForm.imageUrl"
                  data-testid="input-banner-image"
                  placeholder="https://images.unsplash.com/..."
                  class="h-8 text-xs font-mono mt-1"
                />
              </div>
            </div>
          </div>
        </div>

        <SheetFooter class="border-t border-border pt-4 flex-row items-center justify-end gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            class="text-xs"
            :disabled="isSubmitting"
            @click="closeRegisterSheet"
          >
            Hủy Bỏ
          </Button>
          <Button
            type="button"
            size="sm"
            data-testid="btn-submit-banner"
            class="text-xs font-semibold"
            :disabled="isSubmitting"
            @click="handleRegisterBanner"
          >
            <Loader2 v-if="isSubmitting" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>Gửi Ban Quản Trị Duyệt</span>
          </Button>
        </SheetFooter>
      </SheetContent>
    </Sheet>

    <!-- BULK RESULT DIALOG -->
    <BulkResultDialog
      :open="isBulkResultOpen"
      :title="bulkResultTitle"
      :result="bulkResultData"
      @update:open="isBulkResultOpen = $event"
    />
  </div>
</template>
