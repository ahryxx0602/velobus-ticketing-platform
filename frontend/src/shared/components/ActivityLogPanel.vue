<script setup lang="ts">
import { computed, ref } from 'vue'
import { Eye, Filter, RefreshCw, RotateCcw, Search } from 'lucide-vue-next'
import { toast } from 'vue-sonner'
import type { AdminAuditLogDto, PersonalActivityLogDto } from '@/types/api'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'

type LogRow = AdminAuditLogDto | PersonalActivityLogDto

interface Props {
  items: LogRow[]
  loading?: boolean
  totalElements: number
  page: number
  size: number
  showRole?: boolean
  showDiff?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  loading: false,
  showRole: false,
  showDiff: false,
})

const emit = defineEmits<{
  (e: 'filter', payload: { keyword: string; outcome: string; from: string; to: string; page: number }): void
  (e: 'refresh'): void
}>()

const keyword = ref('')
const outcome = ref('')
const fromDate = ref('')
const toDate = ref('')
const selectedLog = ref<LogRow | null>(null)
const detailOpen = ref(false)

const totalPages = computed(() => Math.max(1, Math.ceil(props.totalElements / props.size)))

function applyFilters(targetPage = 0) {
  if (fromDate.value && toDate.value && fromDate.value > toDate.value) {
    toast.error('Từ ngày không được lớn hơn đến ngày.')
    return
  }
  emit('filter', {
    keyword: keyword.value.trim(),
    outcome: outcome.value,
    from: fromDate.value,
    to: toDate.value,
    page: targetPage,
  })
}

function resetLocalFilters() {
  keyword.value = ''
  outcome.value = ''
  fromDate.value = ''
  toDate.value = ''
}

function resetFilters() {
  resetLocalFilters()
  applyFilters(0)
}

defineExpose({
  resetLocalFilters,
})

function openDetail(row: LogRow) {
  selectedLog.value = row
  detailOpen.value = true
}

function formatDateTime(val?: string | null) {
  if (!val) return '-'
  const d = new Date(val)
  if (Number.isNaN(d.getTime())) return val
  return d.toLocaleString('vi-VN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  })
}

interface DiffState {
  isTruncated: boolean
  before?: Record<string, any>
  after?: Record<string, any>
  rawPreview?: string
}

interface SummaryState {
  isTruncated: boolean
  content: string
}

function getDiffState(row: LogRow | null): DiffState | null {
  if (!row || !('diffJson' in row) || !row.diffJson) return null
  try {
    const parsed = JSON.parse(row.diffJson)
    if (parsed && typeof parsed === 'object') {
      if (parsed._truncated === true) {
        let previewText = typeof parsed.preview === 'string' ? parsed.preview : JSON.stringify(parsed, null, 2)
        if (typeof parsed.preview === 'string') {
          try {
            previewText = JSON.stringify(JSON.parse(parsed.preview), null, 2)
          } catch {
            previewText = parsed.preview
          }
        }
        return {
          isTruncated: true,
          rawPreview: previewText,
        }
      }
      return {
        isTruncated: false,
        before: parsed.before ?? {},
        after: parsed.after ?? {},
      }
    }
    return {
      isTruncated: true,
      rawPreview: String(parsed),
    }
  } catch {
    return {
      isTruncated: true,
      rawPreview: row.diffJson,
    }
  }
}

function getSummaryState(raw?: string | null): SummaryState {
  if (!raw) return { isTruncated: false, content: '' }
  try {
    const parsed = JSON.parse(raw)
    if (parsed && typeof parsed === 'object' && parsed._truncated === true) {
      let previewText = typeof parsed.preview === 'string' ? parsed.preview : JSON.stringify(parsed, null, 2)
      if (typeof parsed.preview === 'string') {
        try {
          previewText = JSON.stringify(JSON.parse(parsed.preview), null, 2)
        } catch {
          previewText = parsed.preview
        }
      }
      return {
        isTruncated: true,
        content: previewText,
      }
    }
    return {
      isTruncated: false,
      content: JSON.stringify(parsed, null, 2),
    }
  } catch {
    return {
      isTruncated: false,
      content: raw,
    }
  }
}

const diffState = computed(() => getDiffState(selectedLog.value))
const summaryState = computed(() => getSummaryState(selectedLog.value?.summaryJson))

function truncateText(text?: string | null, len = 64) {
  if (!text) return '-'
  return text.length > len ? `${text.slice(0, len)}...` : text
}
</script>

<template>
  <div class="space-y-4">
    <!-- Bộ lọc -->
    <div class="rounded-xl border border-border bg-card p-4 shadow-sm">
      <div class="grid grid-cols-1 gap-3 md:grid-cols-6 lg:grid-cols-12">
        <div class="relative md:col-span-6 lg:col-span-4">
          <Search class="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            v-model="keyword"
            placeholder="Tìm theo tài khoản, hành động, đối tượng, URI..."
            aria-label="Từ khóa tìm kiếm nhật ký"
            class="pl-9"
            @keyup.enter="applyFilters(0)"
          />
        </div>
        <div class="md:col-span-3 lg:col-span-2">
          <select
            v-model="outcome"
            aria-label="Lọc theo kết quả"
            class="h-10 w-full rounded-md border border-input bg-background px-3 text-sm text-foreground focus:outline-none focus:ring-2 focus:ring-ring"
          >
            <option value="">Tất cả kết quả</option>
            <option value="SUCCESS">SUCCESS</option>
            <option value="FAILED">FAILED</option>
          </select>
        </div>
        <div class="md:col-span-3 lg:col-span-2">
          <Input v-model="fromDate" type="date" aria-label="Từ ngày" />
        </div>
        <div class="md:col-span-3 lg:col-span-2">
          <Input v-model="toDate" type="date" aria-label="Đến ngày" />
        </div>
        <div class="flex items-center gap-2 md:col-span-3 lg:col-span-2 lg:justify-end">
          <Button size="sm" @click="applyFilters(0)">
            <Filter class="mr-1.5 h-4 w-4" />
            Lọc
          </Button>
          <Button
            size="sm"
            variant="outline"
            @click="resetFilters"
            title="Đặt lại bộ lọc"
            aria-label="Đặt lại bộ lọc"
          >
            <RotateCcw class="h-4 w-4" />
          </Button>
          <Button
            size="sm"
            variant="outline"
            @click="emit('refresh')"
            title="Làm mới dữ liệu"
            aria-label="Làm mới dữ liệu"
          >
            <RefreshCw class="h-4 w-4" />
          </Button>
        </div>
      </div>
    </div>

    <!-- Bảng dữ liệu -->
    <div class="overflow-hidden rounded-xl border border-border bg-card shadow-sm">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-sm">
          <thead class="border-b border-border bg-muted/40 text-xs uppercase tracking-wide text-muted-foreground">
            <tr>
              <th class="px-4 py-3 whitespace-nowrap">Thời gian</th>
              <th class="px-4 py-3 whitespace-nowrap">Actor</th>
              <th v-if="showRole" class="px-4 py-3 whitespace-nowrap">Role</th>
              <th class="px-4 py-3 whitespace-nowrap">Hành động</th>
              <th class="px-4 py-3 whitespace-nowrap">Đối tượng</th>
              <th class="px-4 py-3 whitespace-nowrap">Kết quả</th>
              <th class="px-4 py-3 whitespace-nowrap">IP</th>
              <th class="px-4 py-3 whitespace-nowrap">URI</th>
              <th class="px-4 py-3 whitespace-nowrap">Tóm tắt</th>
              <th class="px-4 py-3 text-right whitespace-nowrap">Chi tiết</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-border">
            <tr v-if="loading">
              <td :colspan="showRole ? 10 : 9" class="px-4 py-10 text-center text-muted-foreground">
                Đang tải nhật ký hoạt động...
              </td>
            </tr>
            <tr v-else-if="items.length === 0">
              <td :colspan="showRole ? 10 : 9" class="px-4 py-10 text-center text-muted-foreground">
                Chưa có bản ghi nhật ký nào phù hợp.
              </td>
            </tr>
            <tr
              v-for="row in items"
              v-else
              :key="row.id"
              class="hover:bg-muted/30 transition-colors"
            >
              <td class="px-4 py-3 whitespace-nowrap text-xs text-muted-foreground font-mono">
                {{ formatDateTime(row.createdAt) }}
              </td>
              <td class="px-4 py-3 whitespace-nowrap font-medium text-foreground">
                {{ row.actorUsername }}
              </td>
              <td v-if="showRole" class="px-4 py-3 whitespace-nowrap">
                <span class="inline-flex rounded-md bg-muted px-2 py-0.5 text-xs font-medium text-foreground">
                  {{ 'actorRoles' in row ? row.actorRoles : '-' }}
                </span>
              </td>
              <td class="px-4 py-3 whitespace-nowrap">
                <span class="font-mono text-xs font-semibold text-primary">{{ row.action }}</span>
              </td>
              <td class="px-4 py-3 whitespace-nowrap text-xs">
                <span class="font-medium text-foreground">{{ row.resourceType }}</span>
                <span v-if="row.resourceId" class="ml-1 text-muted-foreground">#{{ row.resourceId }}</span>
              </td>
              <td class="px-4 py-3 whitespace-nowrap">
                <span
                  :class="row.outcome === 'SUCCESS'
                    ? 'bg-emerald-500/15 text-emerald-700 dark:text-emerald-300'
                    : 'bg-destructive/15 text-destructive'"
                  class="inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold"
                >
                  {{ row.outcome }}
                </span>
              </td>
              <td class="px-4 py-3 whitespace-nowrap font-mono text-xs text-muted-foreground">
                {{ row.clientIp || '-' }}
              </td>
              <td class="px-4 py-3 whitespace-nowrap font-mono text-xs text-muted-foreground">
                <span v-if="row.httpMethod" class="mr-1 font-semibold text-foreground">{{ row.httpMethod }}</span>
                {{ truncateText(row.requestUri, 36) }}
              </td>
              <td class="px-4 py-3 max-w-[220px] truncate font-mono text-xs text-muted-foreground">
                {{ truncateText(row.summaryJson, 45) }}
              </td>
              <td class="px-4 py-3 text-right whitespace-nowrap">
                <Button
                  size="sm"
                  variant="ghost"
                  @click="openDetail(row)"
                  title="Xem chi tiết"
                  aria-label="Xem chi tiết nhật ký"
                >
                  <Eye class="h-4 w-4" />
                </Button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- Phân trang -->
      <div class="flex flex-col gap-2 border-t border-border px-4 py-3 text-xs text-muted-foreground sm:flex-row sm:items-center sm:justify-between">
        <span>Tổng cộng {{ totalElements }} bản ghi • Trang {{ page + 1 }} / {{ totalPages }}</span>
        <div class="flex items-center gap-2">
          <Button
            size="sm"
            variant="outline"
            :disabled="page <= 0 || loading"
            @click="applyFilters(page - 1)"
          >
            Trước
          </Button>
          <Button
            size="sm"
            variant="outline"
            :disabled="page + 1 >= totalPages || loading"
            @click="applyFilters(page + 1)"
          >
            Sau
          </Button>
        </div>
      </div>
    </div>

    <!-- Modal Chi tiết -->
    <Dialog v-model:open="detailOpen">
      <DialogContent class="max-w-2xl max-h-[85vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>Chi tiết nhật ký #{{ selectedLog?.id }}</DialogTitle>
          <DialogDescription>
            {{ selectedLog?.action }} • {{ formatDateTime(selectedLog?.createdAt) }}
          </DialogDescription>
        </DialogHeader>

        <div v-if="selectedLog" class="space-y-4 text-sm">
          <div class="grid grid-cols-1 gap-3 rounded-lg border border-border bg-muted/30 p-3 sm:grid-cols-2">
            <div class="min-w-0 break-all"><span class="text-muted-foreground">Tài khoản:</span> <strong class="ml-1">{{ selectedLog.actorUsername }}</strong></div>
            <div><span class="text-muted-foreground">Kết quả:</span> <strong class="ml-1">{{ selectedLog.outcome }}</strong></div>
            <div v-if="showRole && 'actorRoles' in selectedLog" class="min-w-0 break-all sm:col-span-2">
              <span class="text-muted-foreground">Role:</span> <span class="ml-1 font-mono text-xs">{{ selectedLog.actorRoles }}</span>
            </div>
            <div class="min-w-0 break-all"><span class="text-muted-foreground">Đối tượng:</span> <span class="ml-1">{{ selectedLog.resourceType }} {{ selectedLog.resourceId ? '#' + selectedLog.resourceId : '' }}</span></div>
            <div><span class="text-muted-foreground">IP:</span> <span class="ml-1 font-mono text-xs">{{ selectedLog.clientIp || '-' }}</span></div>
            <div class="min-w-0 break-all sm:col-span-2"><span class="text-muted-foreground">URI:</span> <span class="ml-1 font-mono text-xs">{{ selectedLog.httpMethod }} {{ selectedLog.requestUri }}</span></div>
            <div v-if="selectedLog.errorCode" class="min-w-0 break-all text-destructive sm:col-span-2">
              <span>Mã lỗi:</span> <strong class="ml-1 font-mono">{{ selectedLog.errorCode }}</strong>
            </div>
          </div>

          <div v-if="showDiff && diffState" class="space-y-2">
            <div class="flex flex-wrap items-center gap-2">
              <h4 class="font-semibold text-foreground">Thay đổi dữ liệu (Before → After)</h4>
              <span
                v-if="diffState.isTruncated"
                class="inline-flex items-center rounded-full bg-amber-500/15 px-2.5 py-0.5 text-xs font-semibold text-amber-700 dark:text-amber-300"
              >
                Dữ liệu bị cắt bớt do vượt giới hạn
              </span>
            </div>
            <pre
              v-if="diffState.isTruncated"
              class="max-h-60 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-amber-500/30 bg-amber-500/5 p-3 text-xs font-mono text-foreground"
            >{{ diffState.rawPreview }}</pre>
            <div v-else class="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div class="rounded-lg border border-border bg-muted/20 p-3">
                <p class="mb-1 text-xs font-semibold uppercase text-muted-foreground">Trước (Before)</p>
                <pre class="overflow-x-auto text-xs font-mono text-foreground">{{ JSON.stringify(diffState.before ?? {}, null, 2) }}</pre>
              </div>
              <div class="rounded-lg border border-emerald-500/30 bg-emerald-500/5 p-3">
                <p class="mb-1 text-xs font-semibold uppercase text-emerald-700 dark:text-emerald-300">Sau (After)</p>
                <pre class="overflow-x-auto text-xs font-mono text-foreground">{{ JSON.stringify(diffState.after ?? {}, null, 2) }}</pre>
              </div>
            </div>
          </div>

          <div class="space-y-1.5">
            <div class="flex flex-wrap items-center gap-2">
              <h4 class="font-semibold text-foreground">Tóm tắt tham số (summaryJson)</h4>
              <span
                v-if="summaryState.isTruncated"
                class="inline-flex items-center rounded-full bg-amber-500/15 px-2.5 py-0.5 text-xs font-semibold text-amber-700 dark:text-amber-300"
              >
                Dữ liệu bị cắt bớt do vượt giới hạn
              </span>
            </div>
            <pre class="max-h-60 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-border bg-muted/30 p-3 text-xs font-mono text-foreground">{{ summaryState.content || '(Không có dữ liệu tham số)' }}</pre>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  </div>
</template>
