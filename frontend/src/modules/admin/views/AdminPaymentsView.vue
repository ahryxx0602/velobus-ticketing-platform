<script setup>
import { ref, computed, onMounted, h } from 'vue'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import DataTable from '@/components/ui/table/DataTable.vue'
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
import { Alert, AlertTitle, AlertDescription } from '@/components/ui/alert'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'
import { toast } from 'vue-sonner'
import {
  RefreshCw,
  ShieldCheck,
  AlertTriangle,
  AlertCircle
} from 'lucide-vue-next'

const { hasPermission } = useAdminPermissions()

const isLoadingPayments = ref(false)
const paymentsError = ref(null)
const paymentsPage = ref({
  items: [],
  totalElements: 0,
  page: 0,
  size: 10,
  totalPages: 1
})
const reconcilePageSize = ref(10)

const reconciliationList = computed(() => paymentsPage.value.items || [])
const reconciliationTotal = computed(() => paymentsPage.value.totalElements || 0)
const reconcilePage = computed(() => paymentsPage.value.page || 0)
const reconcileTotalPages = computed(() => paymentsPage.value.totalPages || 1)

const isRunningReconciliation = ref(false)
const selectedAlertForConfirm = ref(null)
const isConfirmResolveOpen = ref(false)
const isResolving = ref(false)
const resolveNote = ref('')

function formatCurrency(val) {
  if (val === undefined || val === null) return '—'
  return Number(val).toLocaleString('vi-VN')
}

// Fetch Reconciliation Payments (PAYMENT_LIST_VIEW)
async function fetchReconciliationPayments(page = 0, size = 10) {
  if (!hasPermission('PAYMENT_LIST_VIEW')) {
    paymentsPage.value = { items: [], totalElements: 0, page: 0, size, totalPages: 1 }
    paymentsError.value = null
    return
  }

  isLoadingPayments.value = true
  paymentsError.value = null

  try {
    const res = await adminApi.getPayments({ reconciliationRequired: true, page, size })
    const pageData = res?.data || res || {}
    const items = Array.isArray(pageData.items) ? pageData.items : (Array.isArray(pageData) ? pageData : [])
    const totalElements = typeof pageData.totalElements === 'number' ? pageData.totalElements : items.length
    const currentPage = typeof pageData.page === 'number' ? pageData.page : page
    const totalPages = typeof pageData.totalPages === 'number' ? pageData.totalPages : Math.max(1, Math.ceil(totalElements / size))

    paymentsPage.value = {
      items,
      totalElements,
      page: currentPage,
      size,
      totalPages
    }
  } catch (err) {
    paymentsError.value = err?.message || 'Không thể tải danh sách cảnh báo đối soát từ máy chủ Backend'
    paymentsPage.value = { items: [], totalElements: 0, page: 0, size, totalPages: 1 }
  } finally {
    isLoadingPayments.value = false
  }
}

onMounted(() => {
  fetchReconciliationPayments(reconcilePage.value, reconcilePageSize.value)
})

async function triggerManualReconciliation() {
  isRunningReconciliation.value = true
  try {
    await fetchReconciliationPayments(reconcilePage.value, reconcilePageSize.value)
    if (paymentsError.value) {
      toast.error('Làm mới thất bại', { description: paymentsError.value })
    } else {
      toast.success('Đồng bộ đối soát hoàn tất', {
        description: 'Đã tải dữ liệu đối soát mới nhất từ máy chủ Backend.'
      })
    }
  } finally {
    isRunningReconciliation.value = false
  }
}

function openResolveDialog(item) {
  selectedAlertForConfirm.value = item
  resolveNote.value = `Admin đối soát thủ công mã GD #${item.id || item.paymentReference}`
  isConfirmResolveOpen.value = true
}

async function confirmResolveAlert() {
  const target = selectedAlertForConfirm.value
  if (!target || !hasPermission('PAYMENT_RECONCILE_RESOLVE')) {
    toast.error('Bạn không có quyền thực hiện thao tác này (PAYMENT_RECONCILE_RESOLVE)')
    return
  }

  if (isResolving.value) return

  isResolving.value = true
  try {
    const paymentId = target.id || target.paymentId
    if (!paymentId) {
      throw new Error('Mã định danh giao dịch (Payment ID) không hợp lệ')
    }

    await adminApi.reconcilePayment(paymentId, resolveNote.value)

    toast.success('Đã xác nhận xử lý đối soát', {
      description: `Giao dịch #${paymentId} đã được điều chỉnh và ghi nhận vào Audit Log.`
    })

    isConfirmResolveOpen.value = false
    selectedAlertForConfirm.value = null

    await fetchReconciliationPayments(reconcilePage.value, reconcilePageSize.value)
  } catch (err) {
    toast.error('Xử lý đối soát thất bại', {
      description: err?.message || 'Lỗi kết nối hoặc máy chủ từ chối yêu cầu xử lý'
    })
  } finally {
    isResolving.value = false
  }
}

const reconciliationColumns = [
  {
    accessorKey: 'id',
    header: 'Mã Đối Soát',
    cell: ({ row }) => {
      const item = row.original
      const displayId = item.paymentReference || `REC-${item.id}`
      return h('span', { class: 'font-mono font-bold text-foreground whitespace-nowrap' }, displayId)
    }
  },
  {
    accessorKey: 'bookingId',
    header: 'Mã Đơn / Tham Chiếu',
    cell: ({ row }) => {
      const item = row.original
      return h('div', { class: 'space-y-0.5 whitespace-nowrap' }, [
        h('span', { class: 'font-mono font-semibold text-primary block' }, item.bookingId ? `BKG-${item.bookingId}` : 'N/A'),
        h('span', { class: 'font-mono text-[11px] text-muted-foreground block' }, item.transactionId || item.vnpayTxnRef || '—')
      ])
    }
  },
  {
    accessorKey: 'amount',
    header: () => h('div', { class: 'text-right' }, 'Số Tiền'),
    cell: ({ row }) => {
      const item = row.original
      return h('div', { class: 'text-right font-mono font-bold tabular-nums whitespace-nowrap' }, [
        formatCurrency(item.amount || item.vnpayAmount),
        h('span', { class: 'text-muted-foreground ml-1 font-normal text-[11px]' }, 'đ')
      ])
    }
  },
  {
    accessorKey: 'paymentMethod',
    header: 'Phương Thức',
    cell: ({ row }) => {
      const method = row.original.paymentMethod || 'VNPAY'
      return h(Badge, { variant: 'outline', class: 'font-mono text-[11px] uppercase whitespace-nowrap' }, () => method)
    }
  },
  {
    accessorKey: 'status',
    header: 'Trạng Thái',
    cell: ({ row }) => {
      const isReq = row.original.reconciliationRequired
      const resolved = !isReq && row.original.status === 'SUCCESS'
      return h(
        Badge,
        {
          variant: 'outline',
          class: [
            'whitespace-nowrap font-semibold text-[11px]',
            resolved
              ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-700 dark:text-emerald-400'
              : 'border-destructive/30 bg-destructive/10 text-destructive'
          ]
        },
        () => (resolved ? 'Đã Khớp' : 'Cần Đối Soát')
      )
    }
  },
  {
    id: 'actions',
    header: () => h('div', { class: 'text-right' }, 'Thao Tác'),
    cell: ({ row }) => {
      const item = row.original
      const isReq = item.reconciliationRequired
      if (!isReq) {
        return h('div', { class: 'text-right text-[11px] text-muted-foreground whitespace-nowrap' }, 'Hoàn tất')
      }
      if (!hasPermission('PAYMENT_RECONCILE_RESOLVE')) {
        return h('div', { class: 'text-right text-[11px] text-muted-foreground whitespace-nowrap' }, 'Chỉ xem')
      }
      return h(
        'div',
        { class: 'text-right whitespace-nowrap' },
        h(
          Button,
          {
            size: 'sm',
            class: 'h-8 text-xs font-semibold shadow-xs',
            'data-testid': 'btn-resolve-alert',
            onClick: () => openResolveDialog(item)
          },
          () => 'Xác Nhận Đã Xử Lý'
        )
      )
    }
  }
]

const activeAlertsCount = computed(() => {
  return reconciliationList.value.filter(a => a.reconciliationRequired).length
})
</script>

<template>
  <div class="space-y-6">
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
      <div>
        <h1 class="text-xl sm:text-2xl font-bold tracking-tight text-foreground">
          Đối Soát Thanh Toán
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Giám sát giao dịch phát sinh qua cổng VNPay và đối soát số dư với Ví Ký Quỹ Escrow.
        </p>
      </div>

      <div class="flex items-center gap-2">
        <Button
          variant="outline"
          class="self-start sm:self-auto px-4 py-2 text-xs font-semibold gap-2 shadow-xs"
          data-testid="btn-run-reconciliation"
          :disabled="isRunningReconciliation || isLoadingPayments"
          @click="triggerManualReconciliation"
        >
          <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': isRunningReconciliation || isLoadingPayments }" />
          <span>{{ isRunningReconciliation ? 'Đang đồng bộ...' : 'Làm Mới Danh Sách' }}</span>
        </Button>
      </div>
    </div>

    <!-- Reconciliation Alerts Panel -->
    <Card class="border-border bg-card shadow-xs overflow-hidden">
      <CardHeader class="p-5 border-b border-border flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <CardTitle class="text-base font-bold text-foreground flex items-center gap-2">
            <ShieldCheck class="w-4 h-4 text-primary" />
            <span>Nhật Ký Cảnh Báo Đối Soát Tự Động (VNPay ↔ Ví Ký Quỹ Escrow)</span>
          </CardTitle>
          <CardContent class="p-0 text-xs text-muted-foreground mt-0.5">
            Dữ liệu tải trực tiếp từ máy chủ Backend, phát hiện lệch số dư và cho phép xử lý có kiểm toán.
          </CardContent>
        </div>
        <Badge
          v-if="!paymentsError"
          variant="outline"
          class="font-semibold text-xs self-start sm:self-auto whitespace-nowrap"
          :class="activeAlertsCount > 0 ? 'border-amber-500/30 bg-amber-500/10 text-amber-800 dark:text-amber-300' : 'border-emerald-500/30 bg-emerald-500/10 text-emerald-800 dark:text-emerald-300'"
        >
          {{ activeAlertsCount }} cảnh báo cần xử lý
        </Badge>
      </CardHeader>

      <CardContent class="p-4 space-y-3">
        <!-- Error Alert if Payment List fails -->
        <Alert v-if="paymentsError" variant="destructive" data-testid="payments-list-error">
          <AlertCircle class="h-4 w-4" />
          <AlertTitle>Không thể tải danh sách giao dịch đối soát</AlertTitle>
          <AlertDescription class="flex flex-col sm:flex-row sm:items-center justify-between gap-3 mt-2 text-xs">
            <span>{{ paymentsError }}</span>
            <Button size="sm" variant="outline" class="self-start sm:self-auto h-7 px-3 text-xs bg-background text-foreground" @click="fetchReconciliationPayments">
              Thử lại
            </Button>
          </AlertDescription>
        </Alert>

        <DataTable
          v-else
          :columns="reconciliationColumns"
          :data="reconciliationList"
          :loading="isLoadingPayments"
          :page-size="reconcilePageSize"
          :manual-pagination="true"
          :page-count="reconcileTotalPages"
          :page-index="reconcilePage"
          :total-elements="reconciliationTotal"
          :get-row-id="(row) => String(row.id || row.paymentReference)"
          empty-text="Hiện không có giao dịch nào cần đối soát từ máy chủ."
          @page-change="(p) => fetchReconciliationPayments(p, reconcilePageSize)"
        />
      </CardContent>
    </Card>

    <!-- Confirmation AlertDialog for Resolve Mutation -->
    <AlertDialog v-model:open="isConfirmResolveOpen">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2">
            <AlertTriangle class="w-5 h-5 text-amber-500" />
            <span>Xác nhận xử lý cảnh báo đối soát</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs space-y-2 mt-2">
            <p>
              Bạn sắp xác nhận đã xử lý đối soát cho giao dịch:
              <strong class="text-foreground font-mono">{{ selectedAlertForConfirm?.paymentReference || selectedAlertForConfirm?.id }}</strong>
              <span v-if="selectedAlertForConfirm?.bookingId"> (Đơn: <strong class="text-foreground font-mono">BKG-{{ selectedAlertForConfirm?.bookingId }}</strong>)</span>.
            </p>
            <p class="text-muted-foreground">
              Thao tác này sẽ gửi lệnh xác nhận đến máy chủ Backend và ghi nhận vào nhật ký kiểm toán hệ thống. Vui lòng xác thực trước khi tiếp tục.
            </p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isResolving" @click="isConfirmResolveOpen = false">Hủy bỏ</AlertDialogCancel>
          <AlertDialogAction as-child>
            <Button
              :disabled="isResolving"
              @click.prevent="confirmResolveAlert"
            >
              <RefreshCw v-if="isResolving" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
              <span>{{ isResolving ? 'Đang xử lý...' : 'Xác nhận xử lý' }}</span>
            </Button>
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </div>
</template>
