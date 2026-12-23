<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { authApi } from '@/modules/auth/api'
import type { PersonalActivityLogDto } from '@/types/api'
import ActivityLogPanel from '@/shared/components/ActivityLogPanel.vue'
import { toast } from 'vue-sonner'

const items = ref<PersonalActivityLogDto[]>([])
const loading = ref(false)
const totalElements = ref(0)
const page = ref(0)
const size = 20

const currentFilters = ref({
  keyword: '',
  outcome: '',
  from: '',
  to: '',
})

async function fetchLogs(targetPage = 0) {
  loading.value = true
  page.value = targetPage
  try {
    const res = await authApi.getMyActivityLogs({
      keyword: currentFilters.value.keyword || undefined,
      outcome: currentFilters.value.outcome || undefined,
      from: currentFilters.value.from || undefined,
      to: currentFilters.value.to || undefined,
      page: targetPage,
      size,
    })
    const data = res.data
    items.value = data?.items ?? []
    totalElements.value = data?.totalElements ?? 0
  } catch (err: any) {
    toast.error(err?.response?.data?.message || 'Không thể tải lịch sử hoạt động.')
  } finally {
    loading.value = false
  }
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

onMounted(() => fetchLogs(0))
</script>

<template>
  <div class="mx-auto max-w-6xl px-4 py-8 space-y-6">
    <div class="rounded-xl border border-border bg-card p-5 shadow-sm">
      <h1 class="text-xl font-bold tracking-tight text-foreground">Lịch sử hoạt động của tôi</h1>
      <p class="mt-1 text-sm text-muted-foreground">
        Theo dõi lại các thao tác đăng nhập, đặt vé, hủy vé, thanh toán và liên kết tài khoản của bạn.
      </p>
    </div>

    <ActivityLogPanel
      :items="items"
      :loading="loading"
      :total-elements="totalElements"
      :page="page"
      :size="size"
      :show-role="false"
      :show-diff="false"
      @filter="handleFilter"
      @refresh="fetchLogs(page)"
    />
  </div>
</template>
