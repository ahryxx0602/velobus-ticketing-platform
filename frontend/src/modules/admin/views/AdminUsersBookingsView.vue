<script setup>
import { ref, watch } from 'vue'
import { Users, Shield, Ticket, Zap } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import AdminUsersView from './AdminUsersView.vue'
import AdminRolesView from './AdminRolesView.vue'
import AdminBookingsView from './AdminBookingsView.vue'

const {
  previewRole,
  hasPermission,
  stopRolePreview
} = useAdminPermissions()

// Active main tab: 'USERS' | 'ROLES' | 'BOOKINGS' | ''
const resolveInitialTab = () => {
  if (hasPermission('USER_VIEW')) return 'USERS'
  if (hasPermission('ROLE_MANAGE_CRUD')) return 'ROLES'
  if (hasPermission('BOOKING_VIEW')) return 'BOOKINGS'
  return ''
}
const activeTab = ref(resolveInitialTab())

watch(previewRole, () => {
  if (!activeTab.value) {
    activeTab.value = resolveInitialTab()
  } else if (activeTab.value === 'USERS' && !hasPermission('USER_VIEW')) {
    activeTab.value = resolveInitialTab()
  } else if (activeTab.value === 'ROLES' && !hasPermission('ROLE_MANAGE_CRUD')) {
    activeTab.value = resolveInitialTab()
  } else if (activeTab.value === 'BOOKINGS' && !hasPermission('BOOKING_VIEW')) {
    activeTab.value = resolveInitialTab()
  }
})

const feedbackMessage = ref('')
const feedbackType = ref('success')

function handleChildFeedback(payload) {
  if (!payload || !payload.message) return
  feedbackMessage.value = payload.message
  feedbackType.value = payload.type || 'success'
}
</script>

<template>
  <div class="space-y-6">
    <!-- Header -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div>
        <h1 class="text-2xl sm:text-[28px] font-extrabold tracking-[-0.03em] text-foreground tracking-tight">
          Quản Trị Người Dùng & Hoàn Tiền Cưỡng Chế (Admin Refund)
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Quản lý tài khoản 3 phân mục, ma trận phân quyền 7 Modules × 26 APIs và thực thi hoàn tiền cưỡng chế có kiểm toán.
        </p>
      </div>

      <!-- Preview Mode Banner -->
      <div v-if="previewRole" class="flex items-center gap-2 p-2 rounded-lg bg-status-warning-bg border border-status-warning/25 text-xs">
        <Zap class="w-4 h-4 text-status-warning flex-shrink-0" />
        <span class="text-status-warning font-medium">
          Đang xem thử với: <strong>{{ previewRole.name }}</strong>
        </span>
        <Button size="sm" variant="outline" class="h-6 px-2 text-[12px]" data-testid="btn-stop-preview" @click="stopRolePreview">
          Tắt xem thử
        </Button>
      </div>
    </div>

    <!-- Inline Feedback Notification -->
    <Alert
      v-if="feedbackMessage"
      :variant="feedbackType === 'error' ? 'destructive' : 'default'"
      class="py-2.5 text-xs border"
      data-testid="admin-feedback-msg"
    >
      <AlertDescription>{{ feedbackMessage }}</AlertDescription>
    </Alert>

    <!-- Main Navigation Tabs -->
    <div class="-mx-4 flex items-center gap-1 overflow-x-auto border-b border-border px-4 sm:mx-0 sm:px-0 [scrollbar-width:none]">
      <button
        v-if="hasPermission('USER_VIEW')"
        class="-mb-px flex flex-none items-center gap-1.5 whitespace-nowrap border-b-2 px-3 sm:px-4 py-2.5 text-sm font-semibold transition-colors"
        :class="activeTab === 'USERS' ? 'border-primary text-primary font-bold' : 'border-transparent text-muted-foreground hover:text-foreground'"
        data-testid="tab-admin-users"
        @click="activeTab = 'USERS'"
      >
        <Users class="w-4 h-4" />
        <span>Người Dùng</span>
      </button>

      <button
        v-if="hasPermission('ROLE_MANAGE_CRUD')"
        class="-mb-px flex flex-none items-center gap-1.5 whitespace-nowrap border-b-2 px-3 sm:px-4 py-2.5 text-sm font-semibold transition-colors"
        :class="activeTab === 'ROLES' ? 'border-primary text-primary font-bold' : 'border-transparent text-muted-foreground hover:text-foreground'"
        data-testid="tab-admin-roles"
        @click="activeTab = 'ROLES'"
      >
        <Shield class="w-4 h-4" />
        <span>Vai Trò<span class="hidden sm:inline"> & Phân Quyền (7x26)</span></span>
      </button>

      <button
        v-if="hasPermission('BOOKING_VIEW')"
        class="-mb-px flex flex-none items-center gap-1.5 whitespace-nowrap border-b-2 px-3 sm:px-4 py-2.5 text-sm font-semibold transition-colors"
        :class="activeTab === 'BOOKINGS' ? 'border-primary text-primary font-bold' : 'border-transparent text-muted-foreground hover:text-foreground'"
        data-testid="tab-admin-bookings"
        @click="activeTab = 'BOOKINGS'"
      >
        <Ticket class="w-4 h-4" />
        <span>Đơn Vé<span class="hidden sm:inline"> & Hoàn Tiền</span></span>
      </button>
    </div>

    <!-- Tab 1: Users Management -->
    <AdminUsersView
      v-if="activeTab === 'USERS' && hasPermission('USER_VIEW')"
      :embedded="true"
      @feedback="handleChildFeedback"
    />

    <!-- Tab 2: System Roles & 7x26 Permission Matrix -->
    <AdminRolesView
      v-if="activeTab === 'ROLES' && hasPermission('ROLE_MANAGE_CRUD')"
      :embedded="true"
      @feedback="handleChildFeedback"
    />

    <!-- Tab 3: Bookings Management & Admin Forced Refund -->
    <AdminBookingsView
      v-if="activeTab === 'BOOKINGS' && hasPermission('BOOKING_VIEW')"
      :embedded="true"
      @feedback="handleChildFeedback"
    />
  </div>
</template>
