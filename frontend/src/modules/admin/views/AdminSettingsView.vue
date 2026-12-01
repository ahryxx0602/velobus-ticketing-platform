<script setup>
import { ref, onMounted } from 'vue'
import { toast } from 'vue-sonner'
import {
  MapPin,
  Route,
  Settings as SettingsIcon,
  CheckCircle2,
  Loader2,
  AlertCircle,
  Save,
  Info
} from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card'
import { Badge } from '@/components/ui/badge'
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
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'
import AdminStationsView from './AdminStationsView.vue'
import AdminTripsView from './AdminTripsView.vue'

const { hasPermission } = useAdminPermissions()

const activeSection = ref('all')
const tripsViewRef = ref(null)

// =========================================================================
// GLOBAL SYSTEM SETTINGS (TBL-SYSTEM-SETTINGS)
// =========================================================================
const systemSettings = ref({
  platformName: 'VeloBus - Sàn Vé Xe Khách Cao Cấp',
  defaultCommissionRate: 10.0,
  seatHoldTtlMinutes: 10,
  turnaroundBufferMinutes: 30,
  escrowSettlementDelayHours: 2
})
const settingsLoading = ref(false)
const settingsError = ref('')
const isSavingSettings = ref(false)
const saveSuccessMsg = ref('')
const isConfirmSaveOpen = ref(false)

async function fetchSystemSettings() {
  if (!hasPermission('SYSTEM_SETTINGS_MANAGE')) return
  settingsLoading.value = true
  settingsError.value = ''
  try {
    const res = await adminApi.getSystemSettings()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    if (data && typeof data === 'object') {
      if (data.platformName || data['platform.name']) {
        systemSettings.value.platformName = data.platformName || data['platform.name']
      }
      if (data.defaultCommissionRate !== undefined || data['commission.global_rate'] !== undefined) {
        systemSettings.value.defaultCommissionRate = Number(data.defaultCommissionRate ?? data['commission.global_rate'])
      }
      if (data.seatHoldTtlMinutes !== undefined || data['booking.hold_timeout_minutes'] !== undefined) {
        systemSettings.value.seatHoldTtlMinutes = Number(data.seatHoldTtlMinutes ?? data['booking.hold_timeout_minutes'])
      }
      if (data.turnaroundBufferMinutes !== undefined || data['fleet.turnaround_buffer_minutes'] !== undefined) {
        systemSettings.value.turnaroundBufferMinutes = Number(data.turnaroundBufferMinutes ?? data['fleet.turnaround_buffer_minutes'])
      }
      if (data.escrowSettlementDelayHours !== undefined || data['escrow.settlement_delay_hours'] !== undefined) {
        systemSettings.value.escrowSettlementDelayHours = Number(data.escrowSettlementDelayHours ?? data['escrow.settlement_delay_hours'])
      }
    }
  } catch (err) {
    settingsError.value = err?.response?.data?.message || err?.message || 'Không thể tải cấu hình tham số hệ thống.'
  } finally {
    settingsLoading.value = false
  }
}

function handleOpenConfirmSave() {
  if (!hasPermission('SYSTEM_SETTINGS_MANAGE')) {
    toast.error('Bạn không có quyền quản trị tham số hệ thống (Yêu cầu SYSTEM_SETTINGS_MANAGE).')
    return
  }
  isConfirmSaveOpen.value = true
}

async function executeSaveSettings() {
  if (!hasPermission('SYSTEM_SETTINGS_MANAGE')) return
  isSavingSettings.value = true
  saveSuccessMsg.value = ''
  isConfirmSaveOpen.value = false

  try {
    await adminApi.updateSystemSettings({
      platformName: systemSettings.value.platformName,
      defaultCommissionRate: String(systemSettings.value.defaultCommissionRate),
      seatHoldTtlMinutes: String(systemSettings.value.seatHoldTtlMinutes),
      turnaroundBufferMinutes: String(systemSettings.value.turnaroundBufferMinutes),
      escrowSettlementDelayHours: String(systemSettings.value.escrowSettlementDelayHours)
    })

    saveSuccessMsg.value = 'Đã lưu cấu hình tham số toàn sàn vào cơ sở dữ liệu thành công!'
    toast.success('Đã lưu cấu hình tham số toàn sàn thành công')
    setTimeout(() => {
      saveSuccessMsg.value = ''
    }, 5000)
    await fetchSystemSettings()
  } catch (err) {
    const msg = err?.response?.data?.message || err?.message || 'Lỗi khi lưu tham số toàn sàn.'
    toast.error(msg)
  } finally {
    isSavingSettings.value = false
  }
}

function handleStationsChanged() {
  if (tripsViewRef.value && typeof tripsViewRef.value.fetchStations === 'function') {
    tripsViewRef.value.fetchStations()
  }
}

onMounted(() => {
  fetchSystemSettings()
})
</script>

<template>
  <div class="space-y-8">
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl sm:text-[28px] font-extrabold tracking-[-0.03em] text-foreground">Cấu Hình Toàn Sàn & Danh Mục Tuyến Vận Tải</h1>
        <p class="text-xs text-muted-foreground mt-1">
          Quản trị tham số hệ thống toàn cục, danh mục bến xe liên tỉnh và lịch trình tuyến xe.
        </p>
      </div>

      <!-- Quick Section Anchor Buttons -->
      <div class="flex items-center gap-1.5 bg-muted/40 p-1 rounded-lg border border-border">
        <Button
          variant="ghost"
          size="sm"
          data-testid="tab-settings-system"
          :class="[activeSection === 'system' || activeSection === 'all' ? 'bg-background shadow-xs font-semibold text-foreground' : 'text-muted-foreground']"
          @click="activeSection = 'system'"
          class="h-8 text-xs flex items-center gap-1.5"
        >
          <SettingsIcon class="w-3.5 h-3.5 text-primary" /> Tham Số Toàn Sàn
        </Button>
        <Button
          variant="ghost"
          size="sm"
          data-testid="tab-settings-stations"
          :class="[activeSection === 'stations' ? 'bg-background shadow-xs font-semibold text-foreground' : 'text-muted-foreground']"
          @click="activeSection = 'stations'"
          class="h-8 text-xs flex items-center gap-1.5"
        >
          <MapPin class="w-3.5 h-3.5 text-primary" /> Bến Xe
        </Button>
        <Button
          variant="ghost"
          size="sm"
          data-testid="tab-settings-trips"
          :class="[activeSection === 'trips' ? 'bg-background shadow-xs font-semibold text-foreground' : 'text-muted-foreground']"
          @click="activeSection = 'trips'"
          class="h-8 text-xs flex items-center gap-1.5"
        >
          <Route class="w-3.5 h-3.5 text-primary" /> Tuyến Xe
        </Button>
      </div>
    </div>

    <!-- ========================================================================= -->
    <!-- 1. SECTION: CẤU HÌNH THAM SỐ TOÀN SÀN -->
    <!-- ========================================================================= -->
    <section v-show="activeSection === 'all' || activeSection === 'system'" class="space-y-4">
      <Card class="border-border shadow-sm">
        <CardHeader class="pb-3 border-b border-border flex flex-row items-center justify-between">
          <div>
            <CardTitle class="text-base font-bold flex items-center gap-2">
              <SettingsIcon class="w-4 h-4 text-primary" />
              <span>Cấu Hình Tham Số Vận Hành Toàn Sàn</span>
            </CardTitle>
            <p class="text-[12px] text-muted-foreground mt-0.5">
              Các tham số được lưu trong TBL-SYSTEM-SETTINGS và tiêu thụ theo từng dịch vụ miền chuyên biệt.
            </p>
          </div>
          <Button
            v-if="hasPermission('SYSTEM_SETTINGS_MANAGE')"
            size="sm"
            data-testid="btn-save-settings"
            :disabled="isSavingSettings || settingsLoading"
            @click="handleOpenConfirmSave"
            class="text-xs font-semibold"
          >
            <Loader2 v-if="isSavingSettings" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <Save v-else class="w-3.5 h-3.5 mr-1.5" />
            Lưu Tham Số
          </Button>
        </CardHeader>

        <CardContent class="p-6 space-y-4 text-xs">
          <!-- Alert Success -->
          <Alert v-if="saveSuccessMsg" data-testid="settings-saved-alert" class="bg-status-success-bg text-status-success border-status-success/25">
            <CheckCircle2 class="h-4 w-4 text-status-success" />
            <AlertTitle>Thành công</AlertTitle>
            <AlertDescription>{{ saveSuccessMsg }}</AlertDescription>
          </Alert>

          <!-- Alert Error -->
          <Alert v-if="settingsError" variant="destructive">
            <AlertCircle class="h-4 w-4" />
            <AlertTitle>Lỗi tải tham số</AlertTitle>
            <AlertDescription>{{ settingsError }}</AlertDescription>
          </Alert>

          <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div class="space-y-1.5">
              <label class="block font-semibold text-foreground">Tên Nền Tảng Thương Hiệu Sàn</label>
              <Input
                v-model="systemSettings.platformName"
                :disabled="!hasPermission('SYSTEM_SETTINGS_MANAGE') || isSavingSettings"
                class="h-9 text-xs"
              />
              <p class="text-[12px] text-muted-foreground">
                Tiêu thụ thực tế: PublicSettingsController đọc để hiển thị thông tin nền tảng trên giao diện.
              </p>
            </div>

            <div class="space-y-1.5">
              <label class="block font-semibold text-foreground">Hoa Hồng Mặc Định Toàn Sàn (%)</label>
              <div class="relative">
                <Input
                  v-model.number="systemSettings.defaultCommissionRate"
                  type="number"
                  step="0.5"
                  min="0"
                  max="100"
                  data-testid="input-global-commission"
                  :disabled="!hasPermission('SYSTEM_SETTINGS_MANAGE') || isSavingSettings"
                  class="h-9 text-xs pr-8 tabular-nums font-bold"
                />
                <span class="absolute right-3 top-2 text-muted-foreground text-xs">%</span>
              </div>
              <p class="text-[12px] text-muted-foreground">
                Tiêu thụ thực tế: PartnerQueryService.getGlobalCommissionRate() áp dụng cho nhà xe không có tỷ lệ riêng.
              </p>
            </div>

            <div class="space-y-1.5">
              <label class="block font-semibold text-foreground">
                Thời Gian Giữ Chỗ Tạm Thời (Phút)
                <Badge variant="outline" class="ml-1 text-[9px] text-status-warning border-status-warning/25">Lưu DB (Static 10m in code)</Badge>
              </label>
              <div class="relative">
                <Input
                  v-model.number="systemSettings.seatHoldTtlMinutes"
                  type="number"
                  min="5"
                  max="30"
                  :disabled="!hasPermission('SYSTEM_SETTINGS_MANAGE') || isSavingSettings"
                  class="h-9 text-xs pr-12 tabular-nums font-bold"
                />
                <span class="absolute right-3 top-2 text-muted-foreground text-xs">phút</span>
              </div>
              <p class="text-[12px] text-muted-foreground">
                Lưu trữ cấu hình DB. Lưu ý: BookingCommandServiceImpl hiện cố định thời lượng giữ chỗ 10 phút qua hằng số miền.
              </p>
            </div>

            <div class="space-y-1.5">
              <label class="block font-semibold text-foreground">
                Khoảng Đệm Quay Đầu Tuyến (Phút)
                <Badge variant="outline" class="ml-1 text-[9px] text-status-warning border-status-warning/25">Lưu DB (Static 30m in code)</Badge>
              </label>
              <div class="relative">
                <Input
                  v-model.number="systemSettings.turnaroundBufferMinutes"
                  type="number"
                  min="15"
                  max="120"
                  :disabled="!hasPermission('SYSTEM_SETTINGS_MANAGE') || isSavingSettings"
                  class="h-9 text-xs pr-12 tabular-nums font-bold"
                />
                <span class="absolute right-3 top-2 text-muted-foreground text-xs">phút</span>
              </div>
              <p class="text-[12px] text-muted-foreground">
                Lưu trữ cấu hình DB. Lưu ý: PartnerCommandServiceImpl hiện cố định thời gian quay đầu 30 phút khi lập lịch.
              </p>
            </div>

            <div class="space-y-1.5 md:col-span-2">
              <label class="block font-semibold text-foreground">Thời Gian Khóa Quỹ Escrow Sau Chuyến (Giờ)</label>
              <div class="relative max-w-xs">
                <Input
                  v-model.number="systemSettings.escrowSettlementDelayHours"
                  type="number"
                  min="1"
                  max="48"
                  :disabled="!hasPermission('SYSTEM_SETTINGS_MANAGE') || isSavingSettings"
                  class="h-9 text-xs pr-12 tabular-nums font-bold"
                />
                <span class="absolute right-3 top-2 text-muted-foreground text-xs">giờ</span>
              </div>
              <p class="text-[12px] text-muted-foreground">
                Tiêu thụ thực tế: Tham số quyết toán ví Escrow giải tỏa khiếu nại trước khi hoàn trả số dư khả dụng.
              </p>
            </div>
          </div>
        </CardContent>
      </Card>
    </section>

    <!-- ========================================================================= -->
    <!-- 2. SECTION: MASTER STATIONS CATALOG (Embedded AdminStationsView)          -->
    <!-- ========================================================================= -->
    <section v-show="activeSection === 'all' || activeSection === 'stations'" class="space-y-4">
      <AdminStationsView :embedded="true" @stations-changed="handleStationsChanged" />
    </section>

    <!-- ========================================================================= -->
    <!-- 3. SECTION: SYSTEM TRIPS CATALOG (Embedded AdminTripsView)                -->
    <!-- ========================================================================= -->
    <section v-show="activeSection === 'all' || activeSection === 'trips'" class="space-y-4">
      <AdminTripsView ref="tripsViewRef" :embedded="true" />
    </section>

    <!-- Confirmation Dialog: Save System Settings -->
    <AlertDialog :open="isConfirmSaveOpen" @update:open="(val) => { isConfirmSaveOpen = val }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-primary">
            <Info class="w-5 h-5" />
            Xác Nhận Cập Nhật Tham Số Toàn Sàn
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-2">
            <p>
              Các thay đổi sẽ được ghi nhận vào cơ sở dữ liệu hệ thống (TBL-SYSTEM-SETTINGS) và có hiệu lực tức thì đối với các dịch vụ miền đang tiêu thụ tham số này:
            </p>
            <ul class="list-disc list-inside space-y-1 text-foreground font-mono text-[12px]">
              <li>Tên sàn: {{ systemSettings.platformName }}</li>
              <li>Hoa hồng mặc định: {{ systemSettings.defaultCommissionRate }}%</li>
              <li>Giữ chỗ DB: {{ systemSettings.seatHoldTtlMinutes }} phút (Static 10m trong Booking)</li>
              <li>Đệm quay đầu DB: {{ systemSettings.turnaroundBufferMinutes }} phút (Static 30m trong Partner)</li>
              <li>Giải tỏa Escrow: {{ systemSettings.escrowSettlementDelayHours }} giờ</li>
            </ul>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isSavingSettings">Đóng</AlertDialogCancel>
          <AlertDialogAction
            :disabled="isSavingSettings"
            class="text-xs font-semibold"
            @click="executeSaveSettings"
          >
            <Loader2 v-if="isSavingSettings" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Lưu Cấu Hình
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </div>
</template>
