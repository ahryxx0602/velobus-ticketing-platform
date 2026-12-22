<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import QRCode from 'qrcode'
import { Send, X, ShieldCheck, Loader2, AlertCircle, RefreshCw, ExternalLink } from 'lucide-vue-next'
import { authApi } from '@/modules/auth/api'
import { unwrapApiResponse } from '@/shared/api/httpClient'
import type { TelegramLinkTokenResponse } from '@/types/auth'
import { Button } from '@/components/ui/button'

const emit = defineEmits<{
  (e: 'close'): void
}>()

const tokenData = ref<TelegramLinkTokenResponse | null>(null)
const telegramUrl = ref('')
const qrDataUrl = ref('')
const isLoadingToken = ref(false)
const errorMessage = ref('')

const expiryMinutes = computed(() => {
  const secs = tokenData.value?.expiresInSeconds
  if (typeof secs === 'number' && secs > 0) {
    return Math.max(1, Math.round(secs / 60))
  }
  return 10
})

async function fetchLinkToken() {
  isLoadingToken.value = true
  errorMessage.value = ''
  qrDataUrl.value = ''
  telegramUrl.value = ''
  tokenData.value = null

  try {
    const res = await authApi.generateTelegramOtp()
    const payload = unwrapApiResponse<TelegramLinkTokenResponse>(res)

    const resolvedUrl =
      payload?.deepLink ||
      (payload?.botUsername && payload?.token
        ? `https://t.me/${payload.botUsername}?start=${payload.token}`
        : '')

    if (!payload || !resolvedUrl) {
      throw new Error('Máy chủ không trả về đường dẫn liên kết Telegram hợp lệ.')
    }

    tokenData.value = payload
    telegramUrl.value = resolvedUrl

    try {
      qrDataUrl.value = await QRCode.toDataURL(resolvedUrl, {
        width: 200,
        margin: 2,
        color: {
          dark: '#141413',
          light: '#FFFFFF',
        },
      })
    } catch (qrErr) {
      console.error('Lỗi sinh mã QR Telegram:', qrErr)
    }
  } catch (err: any) {
    errorMessage.value =
      err?.message ||
      'Không thể khởi tạo mã liên kết Telegram. Tính năng này chỉ áp dụng cho tài khoản Quản trị viên hoặc Đối tác Nhà xe.'
  } finally {
    isLoadingToken.value = false
  }
}

onMounted(() => {
  fetchLinkToken()
})
</script>

<template>
  <Teleport to="body">
    <div class="fixed inset-0 bg-background/80 backdrop-blur-sm z-[100] flex items-center justify-center p-4 overflow-y-auto">
      <div class="bg-card rounded-2xl max-w-sm w-full max-h-[90vh] overflow-y-auto my-auto p-6 shadow-2xl border border-border text-center space-y-4">
      <div class="flex items-center justify-between pb-2 border-b border-border">
        <h3 class="text-sm font-bold text-foreground flex items-center gap-1.5">
          <Send class="w-4 h-4 text-status-info" />
          <span>Liên Kết Bot Telegram VeloBus</span>
        </h3>
        <button
          type="button"
          aria-label="Đóng hộp thoại liên kết Telegram"
          @click="emit('close')"
          class="p-1 rounded-md text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
        >
          <X class="w-4 h-4" />
        </button>
      </div>

      <p class="text-xs text-muted-foreground leading-relaxed">
        Quét mã QR hoặc bấm nút bên dưới để mở Telegram Bot, sau đó chọn <strong>Start</strong> trên Telegram để hệ thống xác nhận liên kết trực tiếp qua máy chủ.
      </p>

      <!-- Error State -->
      <div
        v-if="errorMessage"
        data-testid="telegram-error-alert"
        role="alert"
        class="p-3 rounded-xl border border-destructive/30 bg-destructive/10 text-destructive text-xs text-left flex items-start gap-2"
      >
        <AlertCircle class="w-4 h-4 shrink-0 mt-0.5" />
        <div class="space-y-2 flex-1">
          <p class="leading-relaxed">{{ errorMessage }}</p>
          <Button
            type="button"
            variant="outline"
            size="sm"
            data-testid="btn-retry-telegram"
            :disabled="isLoadingToken"
            @click="fetchLinkToken"
            class="h-7 text-xs"
          >
            <RefreshCw class="w-3.5 h-3.5 mr-1" />
            Thử Lại
          </Button>
        </div>
      </div>

      <!-- QR Code Container -->
      <div
        v-else
        class="p-3 bg-muted/40 rounded-2xl border border-border flex justify-center"
      >
        <img
          v-if="qrDataUrl && !isLoadingToken"
          :src="qrDataUrl"
          alt="QR Telegram Deep Link"
          data-testid="img-telegram-qr"
          class="w-48 h-48 rounded-lg shadow-xs bg-white p-1"
        />
        <div
          v-else
          data-testid="telegram-loading-state"
          class="w-48 h-48 flex flex-col items-center justify-center gap-2 text-xs text-muted-foreground"
        >
          <Loader2 class="w-5 h-5 animate-spin text-primary" />
          <span>Đang khởi tạo mã kết nối từ máy chủ...</span>
        </div>
      </div>

      <p
        v-if="tokenData?.instructions && !errorMessage"
        data-testid="telegram-instructions"
        class="text-xs text-muted-foreground bg-muted/40 rounded-lg px-3 py-2 text-left leading-relaxed"
      >
        {{ tokenData.instructions }}
      </p>

      <div class="space-y-2 pt-1">
        <a
          v-if="telegramUrl && !isLoadingToken"
          :href="telegramUrl"
          target="_blank"
          rel="noopener noreferrer"
          data-testid="link-open-telegram"
          class="inline-flex items-center justify-center gap-1.5 w-full py-2.5 bg-primary hover:bg-primary/90 text-primary-foreground font-semibold rounded-lg text-xs shadow-sm transition-all"
        >
          <ExternalLink class="w-3.5 h-3.5" />
          <span>Mở Telegram Bot Ngay</span>
        </a>

        <div class="grid grid-cols-2 gap-2">
          <Button
            type="button"
            variant="outline"
            class="h-9 text-xs font-semibold"
            data-testid="btn-refresh-telegram-token"
            :disabled="isLoadingToken"
            @click="fetchLinkToken"
          >
            <Loader2 v-if="isLoadingToken" class="w-3.5 h-3.5 mr-1 animate-spin" />
            <RefreshCw v-else class="w-3.5 h-3.5 mr-1" />
            <span>Tạo Mã Mới</span>
          </Button>

          <Button
            type="button"
            variant="secondary"
            class="h-9 text-xs font-semibold"
            data-testid="btn-close-telegram"
            @click="emit('close')"
          >
            Đóng
          </Button>
        </div>
      </div>

      <p class="text-[12px] text-muted-foreground flex items-center justify-center gap-1 italic">
        <ShieldCheck class="w-3.5 h-3.5" />
        <span>Mã kết nối an toàn (One-time Token có thời hạn trong {{ expiryMinutes }} phút)</span>
      </p>
      </div>
    </div>
  </Teleport>
</template>
