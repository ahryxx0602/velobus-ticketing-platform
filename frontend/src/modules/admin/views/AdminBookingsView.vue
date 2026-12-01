<script setup>
import { ref, computed, onMounted, h } from 'vue'
import { toast } from 'vue-sonner'
import {
  Banknote,
  RefreshCw,
  AlertCircle
} from 'lucide-vue-next'
import StatusBadge from '@/shared/components/StatusBadge.vue'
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

const props = defineProps({
  embedded: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['feedback'])

const { auth, hasPermission } = useAdminPermissions()

function notify(msg, type = 'success') {
  emit('feedback', { message: msg, type })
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

// Financial forced refund mutation & persistent unknown-outcome guard (FE-HIGH-03)
const selectedBookingForRefund = ref(null)
const isRefundModalOpen = ref(false)
const isRefunding = ref(false)
const unknownOutcomeBookings = ref({})
const isVerifyingServerState = ref(false)

function getUnknownBookingsStorageKey() {
  const adminIdentity =
    auth?.user?.id ||
    auth?.user?.username ||
    auth?.jwtPayload?.sub ||
    'admin'
  return `velobus_unknown_refund_bookings_${adminIdentity}`
}

function restoreUnknownOutcomeBookings() {
  try {
    if (typeof sessionStorage === 'undefined' || typeof sessionStorage.getItem !== 'function') return
    const raw = sessionStorage.getItem(getUnknownBookingsStorageKey())
    if (!raw) return
    const parsed = JSON.parse(raw)
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
      unknownOutcomeBookings.value = parsed
    }
  } catch (_) {}
}

function persistUnknownOutcomeBookings(nextMap) {
  try {
    if (typeof sessionStorage === 'undefined') return
    const key = getUnknownBookingsStorageKey()
    if (!nextMap || Object.keys(nextMap).length === 0) {
      sessionStorage.removeItem(key)
    } else {
      sessionStorage.setItem(key, JSON.stringify(nextMap))
    }
  } catch (_) {}
}

const isUnknownOutcome = computed(() => {
  const refCode = selectedBookingForRefund.value?.bookingReference
  return Boolean(refCode && unknownOutcomeBookings.value[refCode])
})

function markUnknownOutcome(refCode) {
  if (!refCode) return
  const next = { ...unknownOutcomeBookings.value, [refCode]: true }
  unknownOutcomeBookings.value = next
  persistUnknownOutcomeBookings(next)
}

function clearUnknownOutcome(refCode) {
  if (!refCode) return
  const next = { ...unknownOutcomeBookings.value }
  delete next[refCode]
  unknownOutcomeBookings.value = next
  persistUnknownOutcomeBookings(next)
}

onMounted(() => {
  restoreUnknownOutcomeBookings()
  fetchBookings()
})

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

function extractBookingItems(res) {
  const pageData = res?.data || res || {}
  return pageData.items || (Array.isArray(pageData) ? pageData : [])
}

async function verifyBookingServerState() {
  const target = selectedBookingForRefund.value
  if (!target || !target.bookingReference) return
  const bookingRef = target.bookingReference

  isVerifyingServerState.value = true
  try {
    await fetchBookings()
    let updated = allBookings.value.find(b => b.bookingReference === bookingRef)

    // FE-HIGH-03: Nếu đơn vé nằm ở trang khác, truy vấn rộng hơn để tránh false-negative
    if (!updated) {
      const searchParams = { page: 0, size: 50 }
      if (target.userId) searchParams.userId = target.userId
      if (target.tripId) searchParams.tripId = target.tripId

      const searchRes = await adminApi.getBookings(searchParams)
      updated = extractBookingItems(searchRes).find(b => b.bookingReference === bookingRef)

      if (!updated && (target.userId || target.tripId)) {
        const broaderRes = await adminApi.getBookings({ page: 0, size: 50 })
        updated = extractBookingItems(broaderRes).find(b => b.bookingReference === bookingRef)
      }
    }

    if (updated) {
      selectedBookingForRefund.value = updated
      if (updated.status === 'REFUNDED' || updated.status === 'CANCELLED') {
        clearUnknownOutcome(bookingRef)
        notify(`Máy chủ xác nhận đơn #${bookingRef} đã hoàn tất chuyển trạng thái ${updated.status}.`, 'success')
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
        h('span', { class: 'font-mono text-[12px] text-muted-foreground block' }, b.customerPhone || '—')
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
        h('span', { class: 'text-[12px] text-muted-foreground block' }, b.operatorName || '—')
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
        h(Badge, { variant: 'outline', class: 'font-mono text-[11px] px-1 py-0' }, () => s)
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
        h('span', { class: 'text-muted-foreground ml-1 font-normal text-[12px]' }, 'đ')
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
        return h('div', { class: 'text-right text-[12px] text-muted-foreground' }, 'Chỉ xem (Thiếu quyền hoàn vé)')
      }

      if (!isEligible) {
        return h(
          'div',
          { class: 'text-right text-[12px] text-muted-foreground' },
          b.status === 'CANCELLED' || b.status === 'REFUNDED' ? 'Đã hủy / Hoàn tiền' : 'Không khả dụng'
        )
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
  <div :class="props.embedded ? 'space-y-4' : 'space-y-6'">
    <!-- Standalone Page Header -->
    <div v-if="!props.embedded" class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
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

    <!-- Embedded Tab Subheader -->
    <div v-else class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div>
        <h2 class="text-sm font-bold text-foreground">
          Danh Sách Đơn Vé Toàn Sàn & Hoàn Tiền Cưỡng Chế
        </h2>
        <p class="text-xs text-muted-foreground">
          Tra cứu đơn vé của hành khách và thực thi lệnh hoàn tiền 100% khi có tranh chấp hoặc khiếu nại.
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
        <div data-testid="dialog-refund" class="space-y-4">
          <DialogHeader>
            <DialogTitle class="flex items-center gap-2 text-destructive">
              <Banknote class="w-5 h-5" />
              <span>Lệnh Hoàn Tiền Cưỡng Chế 100% (Admin Force Refund)</span>
            </DialogTitle>
            <DialogDescription class="text-xs space-y-2 mt-2">
              <p>
                Đơn vé: <strong class="text-foreground font-mono">{{ selectedBookingForRefund?.bookingReference }}</strong>
              </p>
              <p>
                Số tiền hoàn: <strong class="text-destructive font-mono text-sm">{{ formatVnd(selectedBookingForRefund?.totalAmount) }} đ (100%)</strong>
              </p>
              <p class="text-muted-foreground leading-relaxed">
                Lệnh này sẽ hoàn tiền 100% về tài khoản của hành khách, thu hồi số dư tương ứng từ ví ký quỹ Escrow của nhà xe, và ghi nhận kiểm toán bắt buộc.
              </p>
            </DialogDescription>
          </DialogHeader>

          <Alert v-if="refundError" variant="destructive" class="py-2 text-xs">
            <AlertCircle class="h-4 w-4 shrink-0" />
            <AlertDescription class="leading-relaxed">{{ refundError }}</AlertDescription>
          </Alert>

          <form @submit.prevent="confirmAdminRefund" class="space-y-3 text-xs">
            <div class="space-y-1.5">
              <label class="block font-semibold text-foreground">
                Lý do hoàn tiền kiểm toán (Audit Reason) <span class="text-destructive">*</span>
              </label>
              <Textarea
                v-model="refundReasonInput"
                :disabled="isRefunding"
                placeholder="Nhập lý do chi tiết (tối thiểu 10 ký tự, tối đa 255 ký tự)..."
                :rows="3"
                class="text-xs"
                data-testid="input-refund-reason"
              />
            </div>

            <DialogFooter class="pt-2 flex flex-col sm:flex-row gap-2">
              <Button
                v-if="isUnknownOutcome"
                type="button"
                variant="secondary"
                size="sm"
                class="h-8 text-xs"
                data-testid="btn-verify-server-state"
                :disabled="isVerifyingServerState"
                @click="verifyBookingServerState"
              >
                <RefreshCw v-if="isVerifyingServerState" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
                <span>{{ isVerifyingServerState ? 'Đang xác minh...' : 'Kiểm tra trạng thái máy chủ' }}</span>
              </Button>

              <Button
                type="button"
                variant="outline"
                size="sm"
                class="h-8 text-xs"
                :disabled="isRefunding || isVerifyingServerState"
                @click="isRefundModalOpen = false"
              >
                Hủy bỏ
              </Button>

              <Button
                type="submit"
                variant="destructive"
                size="sm"
                class="h-8 text-xs font-semibold"
                data-testid="btn-confirm-refund"
                :disabled="isRefunding || isUnknownOutcome || isVerifyingServerState"
                @click.prevent="confirmAdminRefund"
              >
                <RefreshCw v-if="isRefunding" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
                <span>{{ isRefunding ? 'Đang thực thi...' : 'Xác Nhận Hoàn Tiền' }}</span>
              </Button>
            </DialogFooter>
          </form>
        </div>
      </DialogContent>
    </Dialog>
  </div>
</template>
