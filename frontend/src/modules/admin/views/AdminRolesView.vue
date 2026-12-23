<script setup>
import { ref, computed, onMounted } from 'vue'
import { toast } from 'vue-sonner'
import {
  Plus,
  Pencil,
  Trash2,
  Zap,
  AlertCircle,
  AlertTriangle,
  RefreshCw,
  RotateCcw,
  Loader2
} from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Card, CardHeader, CardTitle, CardDescription, CardContent } from '@/components/ui/card'
import { Badge } from '@/components/ui/badge'
import { Checkbox } from '@/components/ui/checkbox'
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter
} from '@/components/ui/dialog'
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogCancel
} from '@/components/ui/alert-dialog'
import { Alert, AlertTitle, AlertDescription } from '@/components/ui/alert'
import BulkActionBar from '@/shared/components/BulkActionBar.vue'
import BulkResultDialog from '@/shared/components/BulkResultDialog.vue'
import { ADMIN_PERMISSION_MODULES } from '@/modules/auth/store'
import { useAdminPermissions } from '@/modules/admin/composables/useAdminPermissions'
import { adminApi } from '@/modules/admin/api'

const props = defineProps({
  embedded: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['feedback'])

const {
  isSuperAdmin,
  customRole,
  previewRole,
  hasPermission,
  startRolePreview,
  stopRolePreview
} = useAdminPermissions()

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

const CANONICAL_MODULE_PERMS = {
  MOD_DASHBOARD: ['PAYMENT_REPORT_VIEW', 'PAYMENT_LIST_VIEW', 'PAYMENT_RECONCILE_RESOLVE'],
  MOD_OPERATORS: ['OPERATOR_VIEW', 'OPERATOR_CREATE_UPDATE', 'OPERATOR_APPROVE_REJECT', 'OPERATOR_SUSPEND', 'OPERATOR_COMMISSION_MANAGE'],
  MOD_WITHDRAWALS: ['WITHDRAWAL_VIEW', 'WITHDRAWAL_APPROVE', 'WITHDRAWAL_REJECT'],
  MOD_BANNERS: ['BANNER_VIEW', 'BANNER_CREATE_DELETE', 'BANNER_APPROVE_REJECT'],
  MOD_IAM: ['USER_VIEW', 'USER_CREATE_UPDATE_DELETE', 'USER_STATUS_LOCK', 'USER_PASSWORD_RESET', 'USER_ROLE_ASSIGN', 'ROLE_MANAGE_CRUD'],
  MOD_BOOKINGS: ['BOOKING_VIEW', 'BOOKING_FORCE_REFUND'],
  MOD_SETTINGS: ['STATION_VIEW', 'STATION_CREATE_UPDATE_DELETE', 'TRIP_MANAGE_CRUD', 'SYSTEM_SETTINGS_MANAGE']
}

function validatePermissionCatalog(cat) {
  if (!Array.isArray(cat) || cat.length !== 7) return false
  const canonicalModules = Object.keys(CANONICAL_MODULE_PERMS)
  const incomingModules = new Set()
  const allCodes = new Set()

  for (const m of cat) {
    if (!m || typeof m.moduleCode !== 'string' || !m.moduleCode) return false
    if (typeof m.moduleName !== 'string' || !m.moduleName) return false
    if (!Array.isArray(m.permissions) || m.permissions.length === 0) return false

    if (!CANONICAL_MODULE_PERMS[m.moduleCode]) return false
    incomingModules.add(m.moduleCode)

    const expectedPerms = new Set(CANONICAL_MODULE_PERMS[m.moduleCode])
    const modulePerms = new Set()

    for (const p of m.permissions) {
      if (!p || typeof p.code !== 'string' || !p.code) return false
      if (typeof p.name !== 'string' || !p.name) return false
      if (typeof p.httpMethod !== 'string') return false
      if (typeof p.apiPattern !== 'string') return false

      if (allCodes.has(p.code)) return false
      allCodes.add(p.code)
      modulePerms.add(p.code)

      if (!expectedPerms.has(p.code)) return false
    }

    if (modulePerms.size !== expectedPerms.size) return false
  }

  return incomingModules.size === canonicalModules.length && allCodes.size === 26
}

const permissionCatalog = ref(ADMIN_PERMISSION_MODULES)
const activeTab = ref('ACTIVE')
const systemRoles = ref([])
const isLoadingRoles = ref(false)
const rolesError = ref(null)

// Trash & Bulk state
const trashedRoles = ref([])
const isLoadingTrashedRoles = ref(false)
const trashedRolesError = ref(null)
const selectedRoleIds = ref([])
const isBulkMutating = ref(false)
const bulkResultOpen = ref(false)
const bulkResultTitle = ref('Kết quả xử lý hàng loạt')
const bulkResultData = ref(null)
const isBulkSoftDeleteOpen = ref(false)
const hardDeleteTarget = ref(null)
const isBulkHardDeleteOpen = ref(false)

async function fetchRoles() {
  if (!hasPermission('ROLE_MANAGE_CRUD')) return
  isLoadingRoles.value = true
  rolesError.value = null

  try {
    const catRes = await adminApi.getPermissionsCatalog()
    const cat = catRes?.data || catRes
    if (validatePermissionCatalog(cat)) {
      permissionCatalog.value = cat
    } else {
      permissionCatalog.value = ADMIN_PERMISSION_MODULES
    }
  } catch (_) {
    permissionCatalog.value = ADMIN_PERMISSION_MODULES
  }

  try {
    const res = await adminApi.getRoles()
    const roles = res?.data || res || []
    if (Array.isArray(roles)) {
      systemRoles.value = roles
    }
  } catch (err) {
    rolesError.value = err?.message || 'Không thể tải danh sách vai trò từ máy chủ Backend'
    systemRoles.value = []
  } finally {
    isLoadingRoles.value = false
  }
}

onMounted(() => {
  fetchRoles()
})

// Role Modal
const isRoleModalOpen = ref(false)
const isSavingRole = ref(false)
const editingRole = ref(null)
const roleForm = ref({
  code: '',
  name: '',
  description: '',
  category: 'SYSTEM',
  permissions: []
})
const roleFormError = ref('')

function openCreateRoleModal() {
  editingRole.value = null
  roleFormError.value = ''
  roleForm.value = {
    code: '',
    name: '',
    description: '',
    category: 'SYSTEM',
    permissions: []
  }
  isRoleModalOpen.value = true
}

function openEditRoleModal(role) {
  if (role.systemDefault) {
    notify('Không thể chỉnh sửa 3 Role mặc định gốc của hệ thống (SYSTEM_ROLE_PROTECTED)', 'error')
    return
  }
  editingRole.value = role
  roleFormError.value = ''
  roleForm.value = {
    code: role.code,
    name: role.name,
    description: role.description || '',
    category: role.category || 'SYSTEM',
    permissions: [...(role.permissions || [])]
  }
  isRoleModalOpen.value = true
}

function togglePermission(permCode) {
  const perms = roleForm.value.permissions
  const idx = perms.indexOf(permCode)
  if (idx >= 0) {
    perms.splice(idx, 1)
  } else {
    perms.push(permCode)
  }
}

function isModuleFullySelected(module) {
  const codes = module.permissions.map(p => p.code)
  return codes.every(c => roleForm.value.permissions.includes(c))
}

function toggleModulePermissions(module) {
  const codes = module.permissions.map(p => p.code)
  const allSelected = isModuleFullySelected(module)
  if (allSelected) {
    roleForm.value.permissions = roleForm.value.permissions.filter(p => !codes.includes(p))
  } else {
    const toAdd = codes.filter(c => !roleForm.value.permissions.includes(c))
    roleForm.value.permissions.push(...toAdd)
  }
}

async function handleSaveRole() {
  roleFormError.value = ''
  if (!roleForm.value.name.trim()) {
    roleFormError.value = 'Vui lòng nhập tên hiển thị cho Role'
    return
  }

  isSavingRole.value = true
  try {
    if (!editingRole.value) {
      if (!roleForm.value.code.trim()) {
        throw new Error('Vui lòng nhập mã định danh Role (code)')
      }
      let cleanCode = roleForm.value.code.trim().toUpperCase()
      if (!cleanCode.startsWith('ROLE_')) {
        cleanCode = `ROLE_${cleanCode}`
      }

      await adminApi.createRole({
        code: cleanCode,
        name: roleForm.value.name.trim(),
        description: roleForm.value.description.trim(),
        category: 'SYSTEM',
        permissions: roleForm.value.permissions
      })

      notify(`Đã tạo Role mới "${cleanCode}" với ${roleForm.value.permissions.length}/26 quyền API!`)
      isRoleModalOpen.value = false
      await fetchRoles()
    } else {
      await adminApi.updateRole(editingRole.value.id, {
        code: editingRole.value.code,
        name: roleForm.value.name.trim(),
        description: roleForm.value.description.trim(),
        category: 'SYSTEM',
        permissions: roleForm.value.permissions
      })

      if (previewRole.value?.code === editingRole.value.code) {
        startRolePreview({ ...editingRole.value, permissions: roleForm.value.permissions })
      }

      notify(`Đã cập nhật Role "${editingRole.value.name}"`)
      isRoleModalOpen.value = false
      await fetchRoles()
    }
  } catch (err) {
    roleFormError.value = err?.message || 'Lỗi khi lưu vai trò'
  } finally {
    isSavingRole.value = false
  }
}

const roleToDelete = ref(null)
const isConfirmDeleteRoleOpen = ref(false)
const isDeletingRole = ref(false)

function openDeleteRoleModal(roleItem) {
  if (!roleItem) return
  if (roleItem.systemDefault) {
    notify('Không thể xóa các Role mặc định gốc của hệ thống (SYSTEM_ROLE_PROTECTED)', 'error')
    return
  }
  if (!isSuperAdmin.value && customRole.value === roleItem.code) {
    notify('Bạn không được phép tự xóa chính Role mà tài khoản của bạn đang sử dụng (CANNOT_MODIFY_OWN_ROLE)', 'error')
    return
  }
  if (typeof roleItem.userCount === 'number') {
    if (roleItem.userCount > 0) {
      notify(
        `Không thể xóa Role ${roleItem.code} vì đang có ${roleItem.userCount} tài khoản được gán Role này (ROLE_IN_USE). Vui lòng đổi Role cho người dùng trước.`,
        'error'
      )
      return
    }
  } else if (roleItem.userCount === undefined || roleItem.userCount === null) {
    notify('Chưa có thông tin số lượng người dùng từ máy chủ cho Role này. Vui lòng làm mới danh sách vai trò trước khi xóa.', 'warning')
    return
  }
  roleToDelete.value = roleItem
  isConfirmDeleteRoleOpen.value = true
}

async function confirmDeleteRole() {
  if (!roleToDelete.value) return
  isDeletingRole.value = true
  try {
    const numId = Number(roleToDelete.value.id)
    await adminApi.deleteRole(roleToDelete.value.id)
    selectedRoleIds.value = selectedRoleIds.value.filter(id => id !== numId)
    if (previewRole.value?.code === roleToDelete.value.code) {
      stopRolePreview()
    }
    notify(`Đã xóa Role tùy chỉnh ${roleToDelete.value.code}`, 'success')
    isConfirmDeleteRoleOpen.value = false
    roleToDelete.value = null
    await fetchRoles()
  } catch (err) {
    notify(err?.message || 'Lỗi khi xóa vai trò từ máy chủ Backend', 'error')
  } finally {
    isDeletingRole.value = false
  }
}

function handlePreviewRole(roleItem) {
  if (roleItem.category !== 'SYSTEM') {
    notify('Chế độ Xem thử giao diện Admin chỉ áp dụng cho các Role thuộc nhóm 3: Phía hệ thống (Admin)', 'error')
    return
  }
  startRolePreview(roleItem)
  notify(`Đang bật chế độ Xem thử giao diện với Role: ${roleItem.name} (${roleItem.permissions?.length || 0}/26 quyền API)`)
}

function isRoleSelectable(roleItem) {
  if (!roleItem || roleItem.systemDefault) return false
  if (!isSuperAdmin.value && customRole.value === roleItem.code) return false
  return true
}

const currentSelectableRoles = computed(() => {
  if (activeTab.value === 'TRASH') return trashedRoles.value
  return systemRoles.value.filter(r => isRoleSelectable(r))
})

const isAllCurrentSelected = computed(() => {
  const list = currentSelectableRoles.value
  if (list.length === 0) return false
  return list.every(r => selectedRoleIds.value.includes(Number(r.id)))
})

function toggleSelectAllCurrent(checked) {
  const list = currentSelectableRoles.value
  if (checked) {
    selectedRoleIds.value = list.map(r => Number(r.id))
  } else {
    selectedRoleIds.value = []
  }
}

function toggleRoleSelection(roleItem, checked) {
  const numId = Number(roleItem.id)
  if (checked) {
    if (!selectedRoleIds.value.includes(numId)) {
      selectedRoleIds.value = [...selectedRoleIds.value, numId]
    }
  } else {
    selectedRoleIds.value = selectedRoleIds.value.filter(id => id !== numId)
  }
}

async function fetchTrashedRoles() {
  if (!hasPermission('ROLE_MANAGE_CRUD')) return
  isLoadingTrashedRoles.value = true
  trashedRolesError.value = null
  try {
    const res = await adminApi.getTrashedRoles()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    trashedRoles.value = Array.isArray(data) ? data : []
  } catch (err) {
    trashedRolesError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách vai trò trong thùng rác.'
    trashedRoles.value = []
  } finally {
    isLoadingTrashedRoles.value = false
  }
}

function switchTab(tab) {
  activeTab.value = tab
  selectedRoleIds.value = []
  if (tab === 'TRASH') {
    fetchTrashedRoles()
  } else {
    fetchRoles()
  }
}

function showBulkResult(title, res) {
  const data = res?.data?.data !== undefined ? res.data.data : res?.data
  if (data && typeof data.totalRequested === 'number') {
    bulkResultTitle.value = title
    bulkResultData.value = data
    bulkResultOpen.value = true
  } else {
    notify(`${title} thành công`)
  }
}

async function executeBulkSoftDeleteRoles() {
  if (!hasPermission('ROLE_MANAGE_CRUD') || selectedRoleIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkSoftDeleteRoles(selectedRoleIds.value)
    isBulkSoftDeleteOpen.value = false
    selectedRoleIds.value = []
    showBulkResult('Kết quả chuyển vai trò vào thùng rác', res)
    await fetchRoles()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Lỗi khi xóa hàng loạt vai trò.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function handleRestoreRole(roleItem) {
  if (!hasPermission('ROLE_MANAGE_CRUD')) return
  isBulkMutating.value = true
  try {
    const numId = Number(roleItem.id)
    await adminApi.restoreRole(roleItem.id)
    selectedRoleIds.value = selectedRoleIds.value.filter(id => id !== numId)
    notify(`Đã khôi phục Role ${roleItem.code}`)
    await fetchTrashedRoles()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Không thể khôi phục vai trò.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function handleBulkRestoreRoles() {
  if (!hasPermission('ROLE_MANAGE_CRUD') || selectedRoleIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkRestoreRoles(selectedRoleIds.value)
    selectedRoleIds.value = []
    showBulkResult('Kết quả khôi phục vai trò', res)
    await fetchTrashedRoles()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Lỗi khi khôi phục hàng loạt vai trò.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function executeHardDeleteRole() {
  if (!isSuperAdmin.value || !hardDeleteTarget.value) return
  isBulkMutating.value = true
  try {
    const numId = Number(hardDeleteTarget.value.id)
    await adminApi.hardDeleteRole(hardDeleteTarget.value.id)
    selectedRoleIds.value = selectedRoleIds.value.filter(id => id !== numId)
    notify(`Đã xóa vĩnh viễn Role ${hardDeleteTarget.value.code}`)
    hardDeleteTarget.value = null
    await fetchTrashedRoles()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Không thể xóa vĩnh viễn vai trò.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function executeBulkHardDeleteRoles() {
  if (!isSuperAdmin.value || selectedRoleIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkHardDeleteRoles(selectedRoleIds.value)
    isBulkHardDeleteOpen.value = false
    selectedRoleIds.value = []
    showBulkResult('Kết quả xóa vĩnh viễn vai trò', res)
    await fetchTrashedRoles()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Lỗi khi xóa vĩnh viễn hàng loạt vai trò.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}
</script>

<template>
  <div :class="props.embedded ? 'space-y-4' : 'space-y-6'">
    <!-- Standalone Page Header -->
    <div v-if="!props.embedded" class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div>
        <h1 class="text-xl sm:text-2xl font-bold text-foreground tracking-tight">
          Vai Trò & Phân Quyền
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Quản trị các vai trò trong hệ thống và phân quyền API theo ma trận 7 Modules × 26 APIs.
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

    <!-- Toolbar -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div>
        <h2 class="text-sm font-bold text-foreground">
          Phân Quyền Động Theo Ma Trận 7 Modules × 26 APIs
        </h2>
        <p class="text-xs text-muted-foreground">
          Định nghĩa các Custom Role cho nhân viên hệ thống và cấu hình danh mục API truy cập an toàn.
        </p>
      </div>

      <div class="flex flex-wrap items-center gap-2 self-start sm:self-auto">
        <div class="inline-flex rounded-lg border border-border bg-muted/30 p-0.5">
          <Button
            size="sm"
            :variant="activeTab === 'ACTIVE' ? 'default' : 'ghost'"
            class="h-7 px-3 text-xs font-semibold"
            data-testid="tab-active"
            @click="switchTab('ACTIVE')"
          >
            Đang hoạt động
          </Button>
          <Button
            size="sm"
            :variant="activeTab === 'TRASH' ? 'default' : 'ghost'"
            class="h-7 px-3 text-xs font-semibold gap-1"
            data-testid="tab-trash"
            @click="switchTab('TRASH')"
          >
            <Trash2 class="w-3.5 h-3.5" />
            <span>Thùng rác</span>
          </Button>
        </div>

        <label
          v-if="currentSelectableRoles.length > 0"
          class="inline-flex items-center gap-1.5 text-xs text-muted-foreground cursor-pointer px-2 py-1 rounded-md border border-border bg-card"
        >
          <Checkbox
            :checked="isAllCurrentSelected"
            :data-testid="activeTab === 'TRASH' ? 'select-all-trash-roles' : 'select-all-roles'"
            @update:checked="toggleSelectAllCurrent"
          />
          <span>Chọn tất cả</span>
        </label>

        <Button
          v-if="activeTab === 'ACTIVE' && hasPermission('ROLE_MANAGE_CRUD')"
          size="sm"
          class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs"
          data-testid="btn-create-role-in-tab"
          @click="openCreateRoleModal"
        >
          <Plus class="w-3.5 h-3.5" />
          <span>Tạo Role Mới</span>
        </Button>
      </div>
    </div>

    <!-- Bulk Action Bar -->
    <BulkActionBar
      :selected-count="selectedRoleIds.length"
      item-label="vai trò"
      @clear="selectedRoleIds = []"
    >
      <template v-if="activeTab === 'ACTIVE'">
        <Button
          v-if="hasPermission('ROLE_MANAGE_CRUD')"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-soft-delete-roles"
          :disabled="isBulkMutating"
          @click="isBulkSoftDeleteOpen = true"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Chuyển vào thùng rác</span>
        </Button>
      </template>
      <template v-else>
        <Button
          v-if="hasPermission('ROLE_MANAGE_CRUD')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-restore-roles"
          :disabled="isBulkMutating"
          @click="handleBulkRestoreRoles"
        >
          <RotateCcw class="w-3.5 h-3.5" />
          <span>Khôi phục</span>
        </Button>
        <Button
          v-if="isSuperAdmin"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-hard-delete-roles"
          :disabled="isBulkMutating"
          @click="isBulkHardDeleteOpen = true"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Xóa vĩnh viễn</span>
        </Button>
      </template>
    </BulkActionBar>

    <!-- Trash Tab Content -->
    <template v-if="activeTab === 'TRASH'">
      <Alert v-if="trashedRolesError" variant="destructive">
        <AlertCircle class="h-4 w-4" />
        <AlertTitle>Lỗi tải thùng rác vai trò</AlertTitle>
        <AlertDescription class="flex items-center justify-between text-xs mt-1">
          <span>{{ trashedRolesError }}</span>
          <Button size="sm" variant="outline" class="h-6 px-2 text-xs bg-background text-foreground" @click="fetchTrashedRoles">
            Thử lại
          </Button>
        </AlertDescription>
      </Alert>

      <div v-if="isLoadingTrashedRoles" class="p-8 text-center text-xs text-muted-foreground">
        <Loader2 class="w-6 h-6 animate-spin mx-auto mb-2 text-primary" />
        Đang tải danh sách vai trò trong thùng rác...
      </div>

      <Card v-else-if="trashedRoles.length === 0" class="border-border p-8 text-center text-xs text-muted-foreground">
        Thùng rác trống. Không có Custom Role nào đã bị xóa mềm.
      </Card>

      <div v-else class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
        <Card
          v-for="role in trashedRoles"
          :key="role.id || role.code"
          class="border-border bg-card shadow-xs flex flex-col justify-between"
          :data-testid="`trash-role-card-${role.code}`"
        >
          <CardHeader class="pb-2">
            <div class="flex items-start justify-between gap-2">
              <div class="flex items-start gap-2">
                <Checkbox
                  :checked="selectedRoleIds.includes(Number(role.id))"
                  :data-testid="`select-trash-role-${role.code}`"
                  class="mt-0.5"
                  @update:checked="(val) => toggleRoleSelection(role, val)"
                />
                <div>
                  <CardTitle class="text-xs font-bold text-foreground font-mono">
                    {{ role.code }}
                  </CardTitle>
                  <CardDescription class="text-xs font-semibold text-primary mt-0.5">
                    {{ role.name }}
                  </CardDescription>
                </div>
              </div>
              <Badge variant="outline" class="text-[11px] font-bold text-destructive border-destructive/30">
                Đã xóa
              </Badge>
            </div>
          </CardHeader>

          <CardContent class="space-y-3 pt-0">
            <p class="text-xs text-muted-foreground leading-relaxed line-clamp-2">
              {{ role.description || 'Chưa có mô tả chi tiết cho vai trò này.' }}
            </p>
            <div class="flex items-center justify-end gap-1.5 border-t border-border/50 pt-2">
              <Button
                v-if="hasPermission('ROLE_MANAGE_CRUD')"
                variant="outline"
                size="sm"
                class="h-7 px-2 text-xs gap-1"
                :disabled="isBulkMutating"
                :data-testid="`btn-restore-role-${role.code}`"
                @click="handleRestoreRole(role)"
              >
                <RotateCcw class="w-3 h-3" />
                <span>Khôi phục</span>
              </Button>
              <Button
                v-if="isSuperAdmin"
                variant="destructive"
                size="sm"
                class="h-7 px-2 text-xs gap-1"
                :disabled="isBulkMutating"
                :data-testid="`btn-hard-delete-role-${role.code}`"
                @click="hardDeleteTarget = role"
              >
                <Trash2 class="w-3 h-3" />
                <span>Xóa vĩnh viễn</span>
              </Button>
            </div>
          </CardContent>
        </Card>
      </div>
    </template>

    <template v-else>

    <!-- Error Alert -->
    <Alert v-if="rolesError" variant="destructive">
      <AlertCircle class="h-4 w-4" />
      <AlertTitle>Lỗi tải danh sách vai trò</AlertTitle>
      <AlertDescription class="flex items-center justify-between text-xs mt-1">
        <span>{{ rolesError }}</span>
        <Button size="sm" variant="outline" class="h-6 px-2 text-xs bg-background text-foreground" @click="fetchRoles">
          Thử lại
        </Button>
      </AlertDescription>
    </Alert>

    <!-- Roles Grid -->
    <div class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
      <Card
        v-for="role in systemRoles"
        :key="role.code"
        class="border-border bg-card shadow-xs flex flex-col justify-between"
        :data-testid="`role-card-${role.code}`"
      >
        <CardHeader class="pb-2">
          <div class="flex items-start justify-between gap-2">
            <div class="flex items-start gap-2">
              <Checkbox
                v-if="isRoleSelectable(role)"
                :checked="selectedRoleIds.includes(Number(role.id))"
                :data-testid="`select-role-${role.code}`"
                class="mt-0.5"
                @update:checked="(val) => toggleRoleSelection(role, val)"
              />
              <div>
                <CardTitle class="text-xs font-bold text-foreground font-mono">
                  {{ role.code }}
                </CardTitle>
                <CardDescription class="text-xs font-semibold text-primary mt-0.5">
                  {{ role.name }}
                </CardDescription>
              </div>
            </div>
            <Badge
              variant="outline"
              :class="role.systemDefault ? 'border-primary/30 bg-primary/10 text-primary' : 'border-purple-500/30 bg-purple-500/10 text-purple-700 dark:text-purple-300'"
              class="text-[11px] font-bold"
            >
              {{ role.systemDefault ? 'Mặc định' : 'Custom Role' }}
            </Badge>
          </div>
        </CardHeader>

        <CardContent class="space-y-3 pt-0">
          <p class="text-xs text-muted-foreground leading-relaxed line-clamp-2">
            {{ role.description || 'Chưa có mô tả chi tiết cho vai trò này.' }}
          </p>

          <div class="text-[12px] text-muted-foreground flex items-center justify-between border-t border-border/50 pt-2">
            <span>Quyền API: <strong>{{ role.permissions?.length || 0 }}/26</strong></span>
            <span>Gán: <strong>{{ role.userCount ?? 0 }}</strong> user</span>
          </div>

          <!-- Role Action Toolbar -->
          <div class="flex items-center justify-between pt-1">
            <Button
              v-if="role.category === 'SYSTEM'"
              variant="outline"
              size="sm"
              class="h-7 px-2 text-[12px] gap-1"
              :data-testid="`preview-role-${role.code}`"
              @click="handlePreviewRole(role)"
            >
              <Zap class="w-3 h-3 text-status-warning" />
              <span>Xem thử</span>
            </Button>
            <div v-else />

            <div v-if="!role.systemDefault" class="flex items-center gap-1">
              <Button
                variant="ghost"
                size="sm"
                class="h-7 w-7 p-0"
                :data-testid="`btn-edit-role-${role.code}`"
                @click="openEditRoleModal(role)"
              >
                <Pencil class="h-3 w-3" />
              </Button>
              <Button
                variant="ghost"
                size="sm"
                class="h-7 w-7 p-0 text-destructive hover:bg-destructive/10"
                :data-testid="`btn-delete-role-${role.code}`"
                @click="openDeleteRoleModal(role)"
              >
                <Trash2 class="h-3 w-3" />
              </Button>
            </div>
          </div>
        </CardContent>
      </Card>
    </div>
    </template>

    <!-- Create/Edit Role Dialog & Permission Matrix -->
    <Dialog v-model:open="isRoleModalOpen">
      <DialogContent class="sm:max-w-2xl max-h-[90vh] flex flex-col p-6">
        <DialogHeader>
          <DialogTitle>{{ editingRole ? `Sửa Vai Trò: ${editingRole.name}` : 'Tạo Role Mới' }}</DialogTitle>
          <DialogDescription class="text-xs">
            Cấu hình mã quyền và gán quyền chi tiết theo ma trận 7 Modules × 26 APIs.
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="roleFormError" variant="destructive" class="py-2 text-xs shrink-0 my-2">
          <AlertCircle class="h-4 w-4" />
          <AlertDescription>{{ roleFormError }}</AlertDescription>
        </Alert>

        <form @submit.prevent="handleSaveRole" class="flex flex-col flex-1 min-h-0 space-y-4 text-xs">
          <div class="overflow-y-auto max-h-[58vh] pr-2 space-y-4">
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div class="space-y-1">
                <label class="block font-semibold text-foreground">
                  Mã Role (code) <span v-if="!editingRole" class="text-destructive">*</span>
                </label>
                <Input
                  v-model="roleForm.code"
                  :disabled="Boolean(editingRole) || isSavingRole"
                  placeholder="VD: CONTENT_MOD"
                  class="h-8 text-xs font-mono"
                  data-testid="input-role-code"
                />
              </div>

              <div class="space-y-1">
                <label class="block font-semibold text-foreground">
                  Tên hiển thị <span class="text-destructive">*</span>
                </label>
                <Input
                  v-model="roleForm.name"
                  :disabled="isSavingRole"
                  placeholder="VD: Kiểm Duyệt Nội Dung"
                  class="h-8 text-xs"
                  data-testid="input-role-name"
                />
              </div>
            </div>

            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Mô tả chức năng</label>
              <Input
                v-model="roleForm.description"
                :disabled="isSavingRole"
                placeholder="Mô tả phạm vi trách nhiệm của vai trò này"
                class="h-8 text-xs"
              />
            </div>

            <!-- 7 Modules x 26 Permissions Matrix -->
            <div class="space-y-3 border-t border-border pt-3">
              <div class="flex items-center justify-between">
                <span class="font-bold text-foreground">
                  Ma Trận Phân Quyền (Đã chọn: {{ roleForm.permissions.length }}/26 APIs)
                </span>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  class="h-6 px-2 text-[12px]"
                  data-testid="btn-role-clear-all"
                  @click="roleForm.permissions = []"
                >
                  Bỏ chọn tất cả
                </Button>
              </div>

              <div class="space-y-3">
                <div
                  v-for="mod in permissionCatalog"
                  :key="mod.moduleCode"
                  class="rounded-lg border border-border p-3 space-y-2 bg-muted/20"
                >
                  <div class="flex items-center justify-between border-b border-border/50 pb-2">
                    <span class="font-bold text-foreground text-xs" :data-testid="`module-title-${mod.moduleCode}`">{{ mod.moduleName }}</span>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      class="h-6 px-2 text-[12px]"
                      :data-testid="`toggle-module-${mod.moduleCode}`"
                      @click="toggleModulePermissions(mod)"
                    >
                      {{ isModuleFullySelected(mod) ? 'Bỏ chọn cả nhóm' : 'Chọn cả nhóm' }}
                    </Button>
                  </div>

                  <div class="grid grid-cols-1 sm:grid-cols-2 gap-2 pt-1">
                    <label
                      v-for="perm in mod.permissions"
                      :key="perm.code"
                      class="flex items-start gap-2 p-1.5 rounded hover:bg-muted/40 cursor-pointer"
                    >
                      <Checkbox
                        :checked="roleForm.permissions.includes(perm.code)"
                        :data-testid="`perm-checkbox-${perm.code}`"
                        @update:checked="togglePermission(perm.code)"
                      />
                      <div class="space-y-0.5">
                        <span class="font-medium text-foreground block text-xs" :data-testid="`perm-name-${perm.code}`">{{ perm.name }}</span>
                        <span class="font-mono text-[11px] text-muted-foreground block" :data-testid="`perm-code-${perm.code}`">{{ perm.code }}</span>
                      </div>
                    </label>
                  </div>
                </div>
              </div>
            </div>
          </div>

          <DialogFooter class="border-t border-border pt-3 shrink-0">
            <Button type="button" variant="outline" size="sm" class="h-8 text-xs" :disabled="isSavingRole" @click="isRoleModalOpen = false">
              Hủy
            </Button>
            <Button type="submit" size="sm" class="h-8 text-xs" :disabled="isSavingRole" data-testid="btn-save-role" @click.prevent="handleSaveRole">
              <RefreshCw v-if="isSavingRole" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
              <span>{{ isSavingRole ? 'Đang lưu...' : 'Lưu Thay Đổi' }}</span>
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>

    <!-- Delete Role AlertDialog -->
    <AlertDialog v-model:open="isConfirmDeleteRoleOpen">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2">
            <AlertTriangle class="w-5 h-5 text-destructive" />
            <span>Xác nhận xóa vai trò</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2">
            Bạn có chắc chắn muốn xóa Role <strong class="font-mono text-foreground">{{ roleToDelete?.code }}</strong>? Thao tác này sẽ xóa vĩnh viễn cấu hình phân quyền của Role này.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isDeletingRole" @click="isConfirmDeleteRoleOpen = false">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isDeletingRole"
            @click="confirmDeleteRole"
          >
            {{ isDeletingRole ? 'Đang xóa...' : 'Xác nhận xóa' }}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Soft Delete AlertDialog -->
    <AlertDialog v-model:open="isBulkSoftDeleteOpen">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            <span>Chuyển {{ selectedRoleIds.length }} vai trò vào thùng rác?</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2">
            Các Custom Role được chọn sẽ bị xóa mềm và có thể khôi phục lại từ tab Thùng rác.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating" @click="isBulkSoftDeleteOpen = false">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isBulkMutating"
            @click="executeBulkSoftDeleteRoles"
          >
            {{ isBulkMutating ? 'Đang xử lý...' : 'Xác nhận' }}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Single Hard Delete AlertDialog (Super Admin Only) -->
    <AlertDialog :open="!!hardDeleteTarget" @update:open="(val) => { if (!val) hardDeleteTarget = null }">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            <span>Xóa vĩnh viễn vai trò</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2 space-y-1">
            <p>Bạn có chắc chắn muốn xóa vĩnh viễn Role <strong class="font-mono text-foreground">{{ hardDeleteTarget?.code }}</strong>?</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating" @click="hardDeleteTarget = null">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isBulkMutating"
            data-testid="confirm-hard-delete-role"
            @click="executeHardDeleteRole"
          >
            {{ isBulkMutating ? 'Đang xóa...' : 'Xóa vĩnh viễn' }}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Hard Delete AlertDialog (Super Admin Only) -->
    <AlertDialog v-model:open="isBulkHardDeleteOpen">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            <span>Xóa vĩnh viễn {{ selectedRoleIds.length }} vai trò?</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2 space-y-1">
            <p>Cấu hình phân quyền của các vai trò được chọn sẽ bị xóa hoàn toàn khỏi cơ sở dữ liệu.</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating" @click="isBulkHardDeleteOpen = false">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isBulkMutating"
            data-testid="confirm-bulk-hard-delete-roles"
            @click="executeBulkHardDeleteRoles"
          >
            {{ isBulkMutating ? 'Đang xóa...' : 'Xóa vĩnh viễn' }}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <!-- Bulk Result Dialog -->
    <BulkResultDialog
      v-model:open="bulkResultOpen"
      :title="bulkResultTitle"
      :result="bulkResultData"
    />
  </div>
</template>
