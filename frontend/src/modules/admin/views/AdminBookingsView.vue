<script setup>
import { ref, computed, onMounted, h } from 'vue'
import { toast } from 'vue-sonner'
import {
  Ticket,
  Banknote,
  RefreshCw,
  AlertCircle,
  AlertTriangle
} from 'lucide-vue-next'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import FormField from '@/shared/components/FormField.vue'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import { Badge } from '@/components/ui/badge'
import DataTable from '@/components/ui/table/DataTable.vue'
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter
} from '@/components/ui/dialog'
import { Alert, AlertTitle, AlertDescription } from '@/components/ui/alert'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'

const { hasPermission } = useAdminPermissions()

function notify(msg, type = 'success') {
  if (type === 'error') {
    toast.error(msg)
  } else if (type === 'warning') {
    toast.warning(msg)
  } else if (type === 'info') {
    toast.info(msg)
  } else {
    toast.success(msg)
  }
}

function formatVnd(val) {
  if (val === undefined || val === null) return '0'
  return Number(val).toLocaleString('vi-VN')
}

// Bookings state
const allBookings = ref([])
const isLoadingBookings = ref(false)
const bookingsError = ref(null)
const bookingPage = ref(0)
const bookingPageSize = ref(10)
const bookingTotalElements = ref(0)
const bookingTotalPages = ref(1)

async function fetchBookings() {
  if (!hasPermission('BOOKING_VIEW')) return
  isLoadingBookings.value = true
  bookingsError.value = null

  try {
    const params = {
      page: bookingPage.value,
      size: bookingPageSize.value
    }
    const res = await adminApi.getBookings(params)
    const pageData = res?.data || res || {}
    allBookings.value = pageData.items || (Array.isArray(pageData) ? pageData : [])
    bookingTotalElements.value = pageData.totalElements ?? allBookings.value.length
    bookingTotalPages.value = pageData.totalPages ?? Math.max(1, Math.ceil(bookingTotalElements.value / bookingPageSize.value))
  } catch (err) {
    bookingsError.value = err?.message || 'Không thể tải danh sách đơn vé từ máy chủ Backend'
    allBookings.value = []
    bookingTotalElements.value = 0
  } finally {
    isLoadingBookings.value = false
  }
}

function onBookingPageChange(newPage) {
  bookingPage.value = newPage
  fetchBookings()
}

onMounted(() => {
  fetchBookings()
})

// Financial forced refund mutation
const selectedBookingForRefund = ref(null)
const isRefundModalOpen = ref(false)
const isRefunding = ref(false)
const unknownOutcomeBookings = ref({})
const isVerifyingServerState = ref(false)

const isUnknownOutcome = computed(() => {
  const refCode = selectedBookingForRefund.value?.bookingReference
  return Boolean(refCode && unknownOutcomeBookings.value[refCode])
})

function markUnknownOutcome(refCode) {
  if (!refCode) return
  unknownOutcomeBookings.value = { ...unknownOutcomeBookings.value, [refCode]: true }
}

function clearUnknownOutcome(refCode) {
  if (!refCode) return
  const next = { ...unknownOutcomeBookings.value }
  delete next[refCode]
  unknownOutcomeBookings.value = next
}

const refundReasonInput = ref('')
const refundError = ref('')

function openRefundModal(booking) {
  selectedBookingForRefund.value = booking
  refundReasonInput.value = ''
  if (booking?.bookingReference && unknownOutcomeBookings.value[booking.bookingReference]) {
    refundError.value = 'Yêu cầu hoàn tiền trước đó của đơn vé này chưa xác định kết quả do mất kết nối mạng / timeout. Hệ thống KHÓA gửi lại để bảo vệ tính toàn vẹn tài chính. Vui lòng bấm "Kiểm tra trạng thái máy chủ" để xác minh trước khi thử lại.'
  } else {
    refundError.value = ''
  }
  isRefundModalOpen.value = true
}

async function verifyBookingServerState() {
  const target = selectedBookingForRefund.value
  if (!target || !target.bookingReference) return
  const bookingRef = target.bookingReference

  isVerifyingServerState.value = true
  try {
    await fetchBookings()
    const updated = allBookings.value.find(b => b.bookingReference === bookingRef)
    if (updated) {
      selectedBookingForRefund.value = updated
      if (updated.status === 'CANCELLED') {
        clearUnknownOutcome(bookingRef)
        notify(`Máy chủ xác nhận đơn #${bookingRef} đã hoàn tất chuyển trạng thái CANCELLED.`, 'success')
        isRefundModalOpen.value = false
        return
      } else if (updated.status === 'CONFIRMED') {
        refundError.value = `Máy chủ phản hồi đơn #${bookingRef} hiện vẫn mang trạng thái CONFIRMED. Do yêu cầu hoàn tiền trước đó bị timeout/mất kết nối, giao dịch có thể đang được xử lý ở cổng thanh toán hoặc ngân hàng. Hệ thống giữ cơ chế an toàn fail-closed và TIẾP TỤC KHÓA gửi lại. Vui lòng đối soát thủ công qua cổng thanh toán.`
        notify('Đơn vé vẫn ở trạng thái CONFIRMED nhưng giao dịch hoàn tiền chưa rõ kết quả. Tiếp tục KHÓA để phòng ngừa hoàn tiền trùng lặp.', 'warning')
        return
      }
    }
    notify(`Không thể xác định trạng thái đơn vé #${bookingRef} từ máy chủ. Tiếp tục khóa để đảm bảo an toàn.`, 'warning')
  } catch (err) {
    notify('Lỗi kết nối khi kiểm tra trạng thái máy chủ: ' + (err?.message || ''), 'error')
  } finally {
    isVerifyingServerState.value = false
  }
}

async function confirmAdminRefund() {
  refundError.value = ''
  if (!hasPermission('BOOKING_FORCE_REFUND')) {
    refundError.value = 'Bạn không có quyền thực hiện thao tác hoàn tiền cưỡng chế (BOOKING_FORCE_REFUND)'
    return
  }

  if (isRefunding.value || isUnknownOutcome.value) return

  const target = selectedBookingForRefund.value
  if (!target || !target.bookingReference) {
    refundError.value = 'Định danh đơn vé (bookingReference) không hợp lệ'
    return
  }
  const bookingRef = target.bookingReference

  const trimmedReason = (refundReasonInput.value || '').trim()
  if (!trimmedReason || trimmedReason.length < 10) {
    refundError.value = 'Lý do hoàn tiền cưỡng chế phải rõ ràng (tối thiểu 10 ký tự) để lưu Audit Log'
    return
  }
  if (trimmedReason.length > 255) {
    refundError.value = 'Lý do hoàn tiền không được vượt quá 255 ký tự'
    return
  }

  isRefunding.value = true
  try {
    const res = await adminApi.refundBooking(bookingRef, {
      reason: trimmedReason,
      refundPercentage: 100
    })

    const data = res?.data || res
    if (!data || typeof data !== 'object') {
      markUnknownOutcome(bookingRef)
      throw new Error('Máy chủ trả về phản hồi không hợp lệ cho lệnh hoàn tiền (Malformed RefundResponse). Kết quả chưa xác định.')
    }

    if (!data.bookingReference || data.bookingReference !== bookingRef) {
      markUnknownOutcome(bookingRef)
      throw new Error('Dữ liệu hoàn tiền không khớp mã đơn vé yêu cầu. Kết quả chưa xác định.')
    }

    if (!data.status) {
      markUnknownOutcome(bookingRef)
      throw new Error('Phản hồi hoàn tiền thiếu trạng thái đơn vé từ máy chủ. Kết quả chưa xác định.')
    }

    const hasValidAmount = data.refundAmount !== undefined && data.refundAmount !== null && !isNaN(Number(data.refundAmount))
    const amountStr = hasValidAmount ? `${formatVnd(data.refundAmount)} đ` : '— đ'

    if (typeof data.paymentRefunded !== 'boolean') {
      notify(`Đơn vé #${bookingRef} đã chuyển sang trạng thái ${data.status}, nhưng kết quả hoàn tiền cổng thanh toán chưa được xác nhận. Vui lòng đối soát thủ công.`, 'warning')
    } else if (data.paymentRefunded === false) {
      notify(`Đã cập nhật đơn #${bookingRef} sang ${data.status}, nhưng cổng thanh toán từ chối hoàn tiền (${amountStr}). Cần đối soát bổ sung.`, 'warning')
    } else {
      notify(`Đã hoàn tiền thành công ${amountStr} cho đơn vé #${bookingRef} (Trạng thái: ${data.status})!`, 'success')
    }

    clearUnknownOutcome(bookingRef)
    isRefundModalOpen.value = false
    selectedBookingForRefund.value = null

    try {
      await fetchBookings()
    } catch (_) {
      notify('Hoàn tiền thành công trên máy chủ nhưng làm mới danh sách đơn vé thất bại. Vui lòng bấm làm mới.', 'warning')
    }
  } catch (err) {
    const errMsg = err?.message || ''
    const errCode = err?.code || ''
    const isTimeoutOrNetwork =
      errCode === 'NETWORK_ERROR' ||
      errCode === 'ECONNABORTED' ||
      errCode === 'ERR_NETWORK' ||
      errMsg.toLowerCase().includes('timeout') ||
      errMsg.toLowerCase().includes('kết nối') ||
      err?.name === 'TimeoutError' ||
      errMsg.includes('chưa xác định')

    if (isTimeoutOrNetwork) {
      markUnknownOutcome(bookingRef)
      refundError.value = 'Yêu cầu hoàn tiền bị quá hạn phản hồi (Network Timeout/Disconnect). Trạng thái giao dịch tại máy chủ chưa xác định, hệ thống đã KHÓA gửi lại trên đơn vé này để chống hoàn tiền trùng lặp. Vui lòng kiểm tra lại trạng thái máy chủ hoặc đối soát thủ công.'
    } else {
      refundError.value = errMsg || 'Máy chủ từ chối yêu cầu hoàn tiền cưỡng chế'
    }
  } finally {
    isRefunding.value = false
  }
}

const bookingColumns = [
  {
    accessorKey: 'bookingReference',
    header: 'Mã Đơn Vé',
    cell: ({ row }) => {
      const b = row.original
      const ref = b.bookingReference || `BKG-${b.bookingId || b.id}`
      return h('span', { class: 'font-mono font-bold text-foreground text-xs whitespace-nowrap' }, ref)
    }
  },
  {
    accessorKey: 'userId',
    header: 'Khách Hàng / User ID',
    cell: ({ row }) => {
      const b = row.original
      return h('div', { class: 'space-y-0.5' }, [
        h('span', { class: 'font-semibold text-foreground text-xs block' }, b.customerName || `User #${b.userId}`),
        h('span', { class: 'font-mono text-[11px] text-muted-foreground block' }, b.customerPhone || '—')
      ])
    }
  },
  {
    accessorKey: 'tripId',
    header: 'Chuyến Xe / Tuyến',
    cell: ({ row }) => {
      const b = row.original
      return h('div', { class: 'space-y-0.5' }, [
        h('span', { class: 'text-xs text-foreground block font-medium' }, b.route || `Chuyến #${b.tripId}`),
        h('span', { class: 'text-[11px] text-muted-foreground block' }, b.operatorName || '—')
      ])
    }
  },
  {
    accessorKey: 'seatNumbers',
    header: 'Ghế',
    cell: ({ row }) => {
      const seats = row.original.seatNumbers || []
      if (!seats.length) return h('span', { class: 'text-muted-foreground text-xs' }, '—')
      return h('div', { class: 'flex flex-wrap gap-1' }, seats.map(s =>
        h(Badge, { variant: 'outline', class: 'font-mono text-[10px] px-1 py-0' }, () => s)
      ))
    }
  },
  {
    accessorKey: 'totalAmount',
    header: () => h('div', { class: 'text-right' }, 'Tổng Tiền'),
    cell: ({ row }) => {
      const amt = row.original.totalAmount
      return h('div', { class: 'text-right font-mono font-bold tabular-nums whitespace-nowrap text-xs' }, [
        formatVnd(amt),
        h('span', { class: 'text-muted-foreground ml-1 font-normal text-[11px]' }, 'đ')
      ])
    }
  },
  {
    accessorKey: 'status',
    header: 'Trạng Thái',
    cell: ({ row }) => {
      const s = row.original.status || 'CONFIRMED'
      return h(StatusBadge, { status: s })
    }
  },
  {
    id: 'actions',
    header: () => h('div', { class: 'text-right' }, 'Thao Tác'),
    cell: ({ row }) => {
      const b = row.original
      const ref = b.bookingReference || b.id
      const canRefund = hasPermission('BOOKING_FORCE_REFUND')
      const isEligible = b.status === 'CONFIRMED'

      if (!canRefund) {
        return h('div', { class: 'text-right text-[11px] text-muted-foreground' }, 'Chỉ xem (Thiếu quyền hoàn vé)')
      }

      if (!isEligible) {
        return h('div', { class: 'text-right text-[11px] text-muted-foreground' }, b.status === 'CANCELLED' ? 'Đã hủy / Hoàn tiền' : 'Không khả dụng')
      }

      return h(
        'div',
        { class: 'text-right' },
        h(
          Button,
          {
            variant: 'destructive',
            size: 'sm',
            class: 'h-8 px-2.5 text-xs font-semibold shadow-xs gap-1',
            'data-testid': `btn-admin-refund-${ref}`,
            onClick: () => openRefundModal(b)
          },
          () => [h(Banknote, { class: 'h-3.5 w-3.5' }), 'Hoàn Tiền 100%']
        )
      )
    }
  }
]
</script>

<template>
  <div class="space-y-6">
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div>
        <h1 class="text-xl sm:text-2xl font-bold text-foreground tracking-tight">
          Quản Lý Đơn Đặt Vé
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Tra cứu toàn bộ đơn đặt vé của hành khách và thực thi lệnh hoàn tiền cưỡng chế khi có tranh chấp hoặc khiếu nại.
        </p>
      </div>

      <Button
        variant="outline"
        size="sm"
        class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs self-start sm:self-auto"
        :disabled="isLoadingBookings"
        @click="fetchBookings"
      >
        <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': isLoadingBookings }" />
        <span>Làm Mới</span>
      </Button>
    </div>

    <!-- Error State -->
    <Alert v-if="bookingsError" variant="destructive">
      <AlertCircle class="h-4 w-4" />
      <AlertTitle>Lỗi tải danh sách đơn vé</AlertTitle>
      <AlertDescription class="flex items-center justify-between text-xs mt-1">
        <span>{{ bookingsError }}</span>
        <Button size="sm" variant="outline" class="h-6 px-2 text-xs bg-background text-foreground" @click="fetchBookings">
          Thử lại
        </Button>
      </AlertDescription>
    </Alert>

    <!-- Bookings DataTable -->
    <DataTable
      :columns="bookingColumns"
      :data="allBookings"
      :loading="isLoadingBookings"
      :page-size="bookingPageSize"
      :manual-pagination="true"
      :page-index="bookingPage"
      :page-count="bookingTotalPages"
      :total-elements="bookingTotalElements"
      :get-row-id="(row) => String(row.bookingReference || row.bookingId || row.id)"
      empty-text="Hiện không có đơn vé nào trong hệ thống."
      @update:page-index="onBookingPageChange"
    />

    <!-- Admin Forced Refund Dialog -->
    <Dialog v-model:open="isRefundModalOpen">
      <DialogContent class="sm:max-w-md">
        <DialogHeader>
          <DialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            <span>Xác nhận Hoàn Tiền Cưỡng Chế 100%</span>
          </DialogTitle>
          <DialogDescription class="text-xs space-y-2 mt-2">
            <p>
              Bạn sắp thực thi lệnh hoàn tiền toàn phần cho đơn vé:
              <strong class="font-mono text-foreground">{{ selectedBookingForRefund?.bookingReference }}</strong>
              (Số tiền: <strong class="text-destructive font-mono">{{ formatVnd(selectedBookingForRefund?.totalAmount) }} đ</strong>).
            </p>
            <p class="text-muted-foreground leading-relaxed">
              Thao tác này sẽ hủy ghế, đảo chiều giao dịch ví ký quỹ (Escrow) của nhà xe và ghi nhận vào Audit Log hệ thống.
            </p>
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="refundError" variant="destructive" class="py-2 text-xs my-2">
          <AlertCircle class="h-4 w-4 shrink-0" />
          <AlertDescription class="leading-relaxed">{{ refundError }}</AlertDescription>
        </Alert>

        <div class="space-y-3 py-2 text-xs">
          <FormField label="Lý Do Hoàn Tiền (Audit Log, tối thiểu 10 ký tự)" required>
            <Textarea
              v-model="refundReasonInput"
              placeholder="VD: Nhà xe tự ý hủy chuyến không báo trước theo khiếu nại khách hàng..."
              rows="3"
              class="text-xs"
              data-testid="input-refund-reason"
            />
          </FormField>
        </div>

        <DialogFooter class="pt-2 flex flex-col sm:flex-row gap-2">
          <Button
            v-if="isUnknownOutcome"
            type="button"
            variant="outline"
            size="sm"
            class="h-8 text-xs border-amber-500/40 text-amber-600 dark:text-amber-400 hover:bg-amber-500/10"
            data-testid="btn-verify-server-state"
            :disabled="isVerifyingServerState"
            @click="verifyBookingServerState"
          >
            <RefreshCw v-if="isVerifyingServerState" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>{{ isVerifyingServerState ? 'Đang kiểm tra...' : 'Kiểm tra trạng thái máy chủ' }}</span>
          </Button>

          <Button type="button" variant="outline" size="sm" class="h-8 text-xs" @click="isRefundModalOpen = false">
            Hủy
          </Button>

          <Button
            type="button"
            variant="destructive"
            size="sm"
            class="h-8 text-xs font-semibold"
            data-testid="btn-confirm-admin-refund"
            :disabled="isRefunding || isUnknownOutcome || !refundReasonInput.trim() || refundReasonInput.trim().length < 10"
            @click="confirmAdminRefund"
          >
            <RefreshCw v-if="isRefunding" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            <span>{{ isRefunding ? 'Đang hoàn tiền...' : 'Xác Nhận Hoàn Tiền' }}</span>
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  </div>
</template>
