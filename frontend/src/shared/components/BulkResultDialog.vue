<script setup lang="ts">
import { computed } from 'vue'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { AlertCircle, CheckCircle2 } from 'lucide-vue-next'

export interface BulkFailedItem {
  id: number
  reason: string
}

export interface BulkActionResultData {
  totalRequested: number
  successCount: number
  failureCount: number
  succeededIds: number[]
  failedItems: BulkFailedItem[]
}

const props = withDefaults(
  defineProps<{
    open: boolean
    title?: string
    result: BulkActionResultData | null
  }>(),
  {
    title: 'Kết quả xử lý hàng loạt',
  }
)

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void
}>()

const hasFailures = computed(() => (props.result?.failureCount ?? 0) > 0)
const hasSuccesses = computed(() => (props.result?.successCount ?? 0) > 0)

function closeDialog() {
  emit('update:open', false)
}
</script>

<template>
  <Dialog :open="props.open" @update:open="emit('update:open', $event)">
    <DialogContent class="sm:max-w-lg">
      <div data-testid="bulk-result-dialog">
      <DialogHeader>
        <DialogTitle class="flex items-center gap-2 text-base font-semibold text-foreground">
          <AlertCircle v-if="hasFailures" class="w-5 h-5 text-destructive shrink-0" />
          <CheckCircle2 v-else class="w-5 h-5 text-primary shrink-0" />
          <span>{{ props.title }}</span>
        </DialogTitle>
        <DialogDescription class="text-xs text-muted-foreground">
          Tổng số yêu cầu:
          <strong class="font-mono text-foreground">{{ props.result?.totalRequested ?? 0 }}</strong>
        </DialogDescription>
      </DialogHeader>

      <div v-if="props.result" class="space-y-4 py-1">
        <!-- Summary Metrics -->
        <div class="grid grid-cols-2 gap-3">
          <div class="rounded-lg border border-border bg-muted/40 p-3 flex items-center gap-2.5">
            <CheckCircle2 class="w-4 h-4 text-primary shrink-0" />
            <div>
              <p class="text-[11px] text-muted-foreground">Thành công</p>
              <p class="text-base font-bold font-mono text-foreground" data-testid="bulk-success-count">
                {{ props.result.successCount }}
              </p>
            </div>
          </div>

          <div
            class="rounded-lg border p-3 flex items-center gap-2.5"
            :class="hasFailures ? 'border-destructive/30 bg-destructive/10' : 'border-border bg-muted/40'"
          >
            <AlertCircle
              class="w-4 h-4 shrink-0"
              :class="hasFailures ? 'text-destructive' : 'text-muted-foreground'"
            />
            <div>
              <p class="text-[11px] text-muted-foreground">Thất bại</p>
              <p
                class="text-base font-bold font-mono"
                :class="hasFailures ? 'text-destructive' : 'text-foreground'"
                data-testid="bulk-failure-count"
              >
                {{ props.result.failureCount }}
              </p>
            </div>
          </div>
        </div>

        <!-- Per-Item Failure Reasons -->
        <div v-if="props.result.failedItems?.length" class="space-y-2">
          <p class="text-xs font-semibold text-foreground">
            Chi tiết lỗi ({{ props.result.failedItems.length }} mục)
          </p>
          <div class="max-h-56 overflow-y-auto rounded-lg border border-border divide-y divide-border">
            <div
              v-for="item in props.result.failedItems"
              :key="`${item.id}-${item.reason}`"
              class="px-3 py-2 text-xs flex items-start gap-2 bg-card"
              data-testid="bulk-failed-item"
            >
              <AlertCircle class="w-3.5 h-3.5 text-destructive shrink-0 mt-0.5" />
              <div class="min-w-0 flex-1">
                <span class="font-mono font-semibold text-foreground">ID #{{ item.id }}</span>
                <span class="text-muted-foreground mx-1.5">—</span>
                <span class="text-destructive break-words">{{ item.reason }}</span>
              </div>
            </div>
          </div>
        </div>

        <div
          v-else-if="hasSuccesses"
          class="rounded-lg border border-border bg-muted/30 px-3 py-2.5 text-xs text-muted-foreground flex items-center gap-2"
        >
          <CheckCircle2 class="w-4 h-4 text-primary shrink-0" />
          <span>Tất cả các mục đã được xử lý thành công.</span>
        </div>
      </div>

      <DialogFooter>
        <Button variant="default" size="sm" data-testid="bulk-result-close" @click="closeDialog">
          Đóng
        </Button>
      </DialogFooter>
      </div>
    </DialogContent>
  </Dialog>
</template>
