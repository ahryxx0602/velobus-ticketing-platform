<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { Alert, AlertTitle, AlertDescription } from '@/components/ui/alert'
import { Skeleton } from '@/components/ui/skeleton'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'
import { toast } from 'vue-sonner'
import {
  TrendingUp,
  DollarSign,
  Ticket,
  AlertTriangle,
  AlertCircle,
  RefreshCw,
  ReceiptText,
  ArrowRight
} from 'lucide-vue-next'

const router = useRouter()
const { hasPermission } = useAdminPermissions()

const isLoadingReport = ref(false)
const reportError = ref(null)
const reportData = ref(null)

function formatCurrency(val) {
  if (val === undefined || val === null) return '—'
  return Number(val).toLocaleString('vi-VN')
}

function formatCount(val) {
  if (val === undefined || val === null) return '—'
  return Number(val).toLocaleString('vi-VN')
}

async function fetchReport() {
  if (!hasPermission('PAYMENT_REPORT_VIEW')) {
    reportData.value = null
    reportError.value = null
    return
  }

  isLoadingReport.value = true
  reportError.value = null

  try {
    const res = await adminApi.getPaymentReport()
    reportData.value = res?.data || res || null
  } catch (err) {
    reportError.value = err?.message || 'Không thể tải báo cáo doanh thu tài chính từ máy chủ Backend'
    reportData.value = null
  } finally {
    isLoadingReport.value = false
  }
}

onMounted(() => {
  fetchReport()
})

async function triggerManualRefresh() {
  if (!hasPermission('PAYMENT_REPORT_VIEW')) {
    toast.info('Tài khoản không có quyền xem báo cáo doanh thu')
    return
  }
  await fetchReport()
  if (reportError.value) {
    toast.error('Làm mới thất bại', { description: reportError.value })
  } else {
    toast.success('Đồng bộ báo cáo hoàn tất', {
      description: 'Đã tải dữ liệu báo cáo KPI mới nhất từ máy chủ Backend.'
    })
  }
}
</script>

<template>
  <div class="space-y-6">
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
      <div>
        <h1 class="text-xl sm:text-2xl font-bold tracking-tight text-foreground">
          Tổng Quan Toàn Sàn & Báo Cáo Tài Chính
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Giám sát doanh thu gộp, doanh thu ròng và tổng quan vận hành tài chính sàn VeloBus.
        </p>
      </div>

      <div class="flex items-center gap-2">
        <Button
          v-if="hasPermission('PAYMENT_REPORT_VIEW')"
          variant="outline"
          class="self-start sm:self-auto px-4 py-2 text-xs font-semibold gap-2 shadow-xs"
          data-testid="btn-run-reconciliation"
          :disabled="isLoadingReport"
          @click="triggerManualRefresh"
        >
          <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': isLoadingReport }" />
          <span>{{ isLoadingReport ? 'Đang tải...' : 'Làm Mới Báo Cáo' }}</span>
        </Button>
      </div>
    </div>

    <!-- Error State for Payment Report with Retry Button -->
    <Alert v-if="reportError" variant="destructive" data-testid="dashboard-report-error">
      <AlertCircle class="h-4 w-4" />
      <AlertTitle>Không thể tải báo cáo doanh thu tài chính</AlertTitle>
      <AlertDescription class="flex flex-col sm:flex-row sm:items-center justify-between gap-3 mt-2 text-xs">
        <span>{{ reportError }}</span>
        <Button size="sm" variant="outline" class="self-start sm:self-auto h-7 px-3 text-xs bg-background text-foreground" @click="fetchReport">
          Thử lại
        </Button>
      </AlertDescription>
    </Alert>

    <!-- Loading State: Skeletons for KPI Report -->
    <div v-else-if="isLoadingReport && !reportData" class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4" data-testid="dashboard-report-loading">
      <Card v-for="i in 4" :key="i" class="border-border bg-card p-4 space-y-3">
        <Skeleton class="h-4 w-24" />
        <Skeleton class="h-8 w-36" />
        <Skeleton class="h-3 w-28" />
      </Card>
    </div>

    <!-- 4 KPI System Cards -->
    <div v-else-if="hasPermission('PAYMENT_REPORT_VIEW') && reportData" class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4" data-testid="dashboard-kpi-grid">
      <!-- 1. Gross Revenue -->
      <Card class="border-border bg-card shadow-xs">
        <CardHeader class="pb-2 flex flex-row items-center justify-between space-y-0">
          <CardTitle class="text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Doanh Thu Gộp
          </CardTitle>
          <div class="p-2 rounded-lg bg-primary/10 text-primary flex-shrink-0">
            <TrendingUp class="w-4 h-4" />
          </div>
        </CardHeader>
        <CardContent class="space-y-1">
          <p class="text-2xl font-extrabold text-foreground tabular-nums font-mono whitespace-nowrap" data-testid="kpi-gmv" data-kpi="gross-revenue">
            {{ formatCurrency(reportData.grossRevenue) }}<span v-if="reportData.grossRevenue !== null && reportData.grossRevenue !== undefined" class="text-xs font-bold text-muted-foreground ml-1">đ</span>
          </p>
          <p class="text-[11px] text-muted-foreground">
            Tổng giá trị thanh toán phát sinh qua cổng VNPay
          </p>
        </CardContent>
      </Card>

      <!-- 2. Net Revenue -->
      <Card class="border-border bg-card shadow-xs border-primary/30">
        <CardHeader class="pb-2 flex flex-row items-center justify-between space-y-0">
          <CardTitle class="text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Doanh Thu Ròng
          </CardTitle>
          <div class="p-2 rounded-lg bg-primary/10 text-primary flex-shrink-0">
            <DollarSign class="w-4 h-4" />
          </div>
        </CardHeader>
        <CardContent class="space-y-1">
          <p class="text-2xl font-extrabold text-primary tabular-nums font-mono whitespace-nowrap" data-testid="kpi-commission" data-kpi="net-revenue">
            {{ formatCurrency(reportData.netRevenue) }}<span v-if="reportData.netRevenue !== null && reportData.netRevenue !== undefined" class="text-xs font-bold ml-1">đ</span>
          </p>
          <p class="text-[11px] text-muted-foreground">
            Doanh thu thực tế sau khi trừ các khoản hoàn tiền
          </p>
        </CardContent>
      </Card>

      <!-- 3. Successful Payments -->
      <Card class="border-border bg-card shadow-xs">
        <CardHeader class="pb-2 flex flex-row items-center justify-between space-y-0">
          <CardTitle class="text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Thanh Toán Thành Công
          </CardTitle>
          <div class="p-2 rounded-lg bg-amber-500/10 text-amber-600 dark:text-amber-400 flex-shrink-0">
            <Ticket class="w-4 h-4" />
          </div>
        </CardHeader>
        <CardContent class="space-y-1">
          <p class="text-2xl font-extrabold text-foreground tabular-nums font-mono whitespace-nowrap" data-testid="kpi-bookings" data-kpi="success-count">
            {{ formatCount(reportData.successCount) }}<span v-if="reportData.successCount !== null && reportData.successCount !== undefined" class="text-xs font-bold text-muted-foreground ml-1">GD</span>
          </p>
          <p class="text-[11px] text-muted-foreground">
            Tổng số giao dịch thanh toán thành công qua cổng
          </p>
        </CardContent>
      </Card>

      <!-- 4. Pending Reconciliation -->
      <Card class="border-border bg-card shadow-xs">
        <CardHeader class="pb-2 flex flex-row items-center justify-between space-y-0">
          <CardTitle class="text-xs font-bold uppercase tracking-wider text-muted-foreground">
            Cần Đối Soát
          </CardTitle>
          <div class="p-2 rounded-lg bg-rose-500/10 text-rose-600 dark:text-rose-400 flex-shrink-0">
            <AlertTriangle class="w-4 h-4" />
          </div>
        </CardHeader>
        <CardContent class="space-y-1">
          <p class="text-2xl font-extrabold text-foreground tabular-nums font-mono whitespace-nowrap" data-testid="kpi-operators" data-kpi="reconciliation-count">
            {{ formatCount(reportData.reconciliationCount) }}<span v-if="reportData.reconciliationCount !== null && reportData.reconciliationCount !== undefined" class="text-xs font-bold text-muted-foreground ml-1">GD</span>
          </p>
          <p class="text-[11px] text-muted-foreground">
            Số giao dịch lệch số dư VNPay ↔ Escrow cần xử lý
          </p>
        </CardContent>
      </Card>
    </div>

    <!-- Quick Navigation to Reconciliation if user has PAYMENT_LIST_VIEW -->
    <Card v-if="hasPermission('PAYMENT_LIST_VIEW')" class="border-border bg-card shadow-xs">
      <CardContent class="p-5 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
        <div class="flex items-center gap-3">
          <div class="p-2.5 rounded-lg bg-primary/10 text-primary flex-shrink-0">
            <ReceiptText class="w-5 h-5" />
          </div>
          <div>
            <h3 class="text-sm font-bold text-foreground">Đối Soát Thanh Toán & Cảnh Báo Lệch Số Dư</h3>
            <p class="text-xs text-muted-foreground mt-0.5">
              Xem chi tiết bảng giao dịch thanh toán và thực hiện xử lý đối soát có kiểm toán.
            </p>
          </div>
        </div>
        <Button
          variant="default"
          size="sm"
          class="gap-1.5 text-xs font-semibold whitespace-nowrap self-stretch sm:self-auto"
          @click="router.push('/admin/payments')"
        >
          <span>Mở Đối Soát Thanh Toán</span>
          <ArrowRight class="w-3.5 h-3.5" />
        </Button>
      </CardContent>
    </Card>
  </div>
</template>
