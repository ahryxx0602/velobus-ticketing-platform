<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Clock, ShieldAlert, Users, Building2, ShieldCheck } from 'lucide-vue-next'
import { adminApi } from '@/modules/admin/api'
import { useAuthStore } from '@/modules/auth/store'
import type { AdminAuditLogDto, AuditScope } from '@/types/api'
import ActivityLogPanel from '@/shared/components/ActivityLogPanel.vue'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { toast } from 'vue-sonner'

const auth = useAuthStore()

const activeScope = ref<AuditScope>('CUSTOMER')
const panelRef = ref<InstanceType<typeof ActivityLogPanel> | null>(null)
const items = ref<AdminAuditLogDto[]>([])
const loading = ref(false)
const totalElements = ref(0)
const page = ref(0)
const size = 20
let latestRequestId = 0

const currentFilters = ref({
  keyword: '',
  outcome: '',
  from: '',
  to: '',
})

const retentionDays = ref(3)
const retentionInput = ref(3)
const savingRetention = ref(false)

const canConfigRetention = computed(() => auth.isSuperAdmin || auth.hasPermission('AUDIT_LOG_CONFIG'))

const scopeTabs: { key: AuditScope; label: string; icon: any }[] = [
  { key: 'CUSTOMER', label: 'Khách hàng (Customer)', icon: Users },
  { key: 'OPERATOR', label: 'Nhà xe (Operator)', icon: Building2 },
  { key: 'ADMIN', label: 'Quản trị viên (Admin)', icon: ShieldCheck },
]

async function fetchLogs(targetPage = 0) {
  const requestId = ++latestRequestId
  loading.value = true
  page.value = targetPage
  try {
    const res = await adminApi.getAuditLogs({
      scope: activeScope.value,
      keyword: currentFilters.value.keyword || undefined,
      outcome: currentFilters.value.outcome || undefined,
      from: currentFilters.value.from || undefined,
      to: currentFilters.value.to || undefined,
      page: targetPage,
      size,
    })
    if (requestId !== latestRequestId) return
    const data = res.data
    items.value = data?.items ?? []
    totalElements.value = data?.totalElements ?? 0
  } catch (err: any) {
    if (requestId !== latestRequestId) return
    toast.error(err?.message || err?.response?.data?.message || 'Không thể tải nhật ký hoạt động.')
  } finally {
    if (requestId === latestRequestId) {
      loading.value = false
    }
  }
}

async function fetchRetention() {
  try {
    const res = await adminApi.getAuditRetention()
    const days = res.data?.retentionDays ?? 3
    retentionDays.value = days
    retentionInput.value = days
  } catch {
    // fallback default 3
  }
}

async function saveRetention() {
  const days = Number(retentionInput.value)
  if (!Number.isInteger(days) || days < 1 || days > 90) {
    toast.error('Thời gian lưu trữ phải là số nguyên từ 1 đến 90 ngày.')
    return
  }
  savingRetention.value = true
  try {
    const res = await adminApi.updateAuditRetention(days)
    retentionDays.value = res.data?.retentionDays ?? days
    retentionInput.value = retentionDays.value
    toast.success(`Đã lưu cấu hình lưu trữ tối đa ${retentionDays.value} ngày.`)
    fetchLogs(page.value)
  } catch (err: any) {
    toast.error(err?.message || err?.response?.data?.message || 'Bạn không có quyền cấu hình thời gian lưu trữ.')
  } finally {
    savingRetention.value = false
  }
}

function switchScope(scope: AuditScope) {
  activeScope.value = scope
  currentFilters.value = {
    keyword: '',
    outcome: '',
    from: '',
    to: '',
  }
  panelRef.value?.resetLocalFilters()
  fetchLogs(0)
}

function handleFilter(payload: { keyword: string; outcome: string; from: string; to: string; page: number }) {
  currentFilters.value = {
    keyword: payload.keyword,
    outcome: payload.outcome,
    from: payload.from,
    to: payload.to,
  }
  fetchLogs(payload.page)
}

onMounted(() => {
  fetchLogs(0)
  fetchRetention()
})
</script>

<template>
  <div class="space-y-6">
    <!-- Header + Retention Config -->
    <div class="flex flex-col gap-4 rounded-xl border border-border bg-card p-5 shadow-sm lg:flex-row lg:items-center lg:justify-between">
      <div>
        <h1 class="text-xl font-bold tracking-tight text-foreground">Nhật ký hoạt động hệ thống</h1>
        <p class="mt-1 text-sm text-muted-foreground">
          Theo dõi toàn bộ thao tác thay đổi dữ liệu và xác thực theo 3 nhóm vai trò. Dữ liệu chỉ đọc, tự động dọn theo chu kỳ lưu trữ.
        </p>
      </div>

      <div class="flex flex-wrap items-center gap-3 rounded-lg border border-border bg-muted/30 px-4 py-2.5">
        <div class="flex items-center gap-2 text-sm">
          <Clock class="h-4 w-4 text-primary" />
          <span class="text-muted-foreground">Lưu trữ tối đa:</span>
          <strong class="text-foreground">{{ retentionDays }} ngày</strong>
        </div>
        <div v-if="canConfigRetention" class="flex items-center gap-2 border-l border-border pl-3">
          <Input
            v-model.number="retentionInput"
            type="number"
            min="1"
            max="90"
            class="h-8 w-20 text-center text-sm"
            aria-label="Số ngày lưu trữ"
          />
          <Button size="sm" :disabled="savingRetention" @click="saveRetention">
            {{ savingRetention ? 'Đang lưu...' : 'Lưu' }}
          </Button>
        </div>
        <span v-else class="inline-flex items-center gap-1 text-xs text-muted-foreground">
          <ShieldAlert class="h-3.5 w-3.5" /> Chỉ đọc
        </span>
      </div>
    </div>

    <!-- 3 Tabs theo 3 Role chính -->
    <div class="flex flex-wrap gap-2 border-b border-border pb-3">
      <button
        v-for="tab in scopeTabs"
        :key="tab.key"
        type="button"
        @click="switchScope(tab.key)"
        :class="activeScope === tab.key
          ? 'bg-primary text-primary-foreground shadow-sm'
          : 'bg-card text-muted-foreground hover:bg-muted hover:text-foreground border border-border'"
        class="inline-flex items-center gap-2 rounded-lg px-4 py-2 text-sm font-semibold transition-colors"
      >
        <component :is="tab.icon" class="h-4 w-4" />
        {{ tab.label }}
      </button>
    </div>

    <ActivityLogPanel
      ref="panelRef"
      :items="items"
      :loading="loading"
      :total-elements="totalElements"
      :page="page"
      :size="size"
      :show-role="true"
      :show-diff="true"
      @filter="handleFilter"
      @refresh="fetchLogs(page)"
    />
  </div>
</template>
