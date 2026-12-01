<script setup>
import { ref, computed, onMounted, h } from 'vue'
import { toast } from 'vue-sonner'
import {
  Plus,
  Pencil,
  KeyRound,
  Lock,
  Unlock,
  Trash2,
  Search,
  AlertCircle,
  AlertTriangle,
  RefreshCw,
  MoreHorizontal
} from 'lucide-vue-next'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import { Button } from '@/components/ui/button'
import { Input, PasswordInput } from '@/components/ui/input'
import { Badge } from '@/components/ui/badge'
import DataTable from '@/components/ui/table/DataTable.vue'
import {
  Select,
  SelectTrigger,
  SelectValue,
  SelectContent,
  SelectItem
} from '@/components/ui/select'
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
import {
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator
} from '@/components/ui/dropdown-menu'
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

const {
  auth,
  isSuperAdmin,
  hasPermission
} = useAdminPermissions()

const currentUsername = computed(() => {
  if (auth?.user?.username) return auth.user.username
  if (auth?.jwtPayload?.sub) return auth.jwtPayload.sub
  if (auth?.jwtPayload?.username) return auth.jwtPayload.username
  if (auth?.isSuperAdmin) return 'admin'
  return ''
})
const currentUserId = computed(() => auth?.user?.id || auth?.jwtPayload?.userId || null)

function isSelfUser(u) {
  if (!u) return false
  if (u.isSelf) return true
  if (currentUserId.value && u.id && String(currentUserId.value) === String(u.id)) return true
  if (currentUsername.value && u.username && currentUsername.value.toLowerCase() === u.username.toLowerCase()) return true
  return false
}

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

// 1. Users list state
const users = ref([])
const isLoadingUsers = ref(false)
const usersError = ref(null)
const userPage = ref(0)
const userPageSize = ref(10)
const userTotalElements = ref(0)
const userTotalPages = ref(1)

const activeUserCategory = ref('ALL')
const userSearchKeyword = ref('')

// Roles for select
const systemRoles = ref([])

async function fetchRoles() {
  try {
    const res = await adminApi.getRoles()
    const roles = res?.data || res || []
    if (Array.isArray(roles)) {
      systemRoles.value = roles
    }
  } catch (_) {
    systemRoles.value = []
  }
}

function getRoleInfo(roleCode) {
  return (
    systemRoles.value.find(r => r.code === roleCode) || {
      code: roleCode,
      name: roleCode,
      category: roleCode === 'ROLE_CUSTOMER' ? 'CUSTOMER' : roleCode === 'ROLE_OPERATOR' ? 'OPERATOR' : 'SYSTEM',
      permissions: []
    }
  )
}

async function fetchUsers() {
  if (!hasPermission('USER_VIEW')) return
  isLoadingUsers.value = true
  usersError.value = null

  try {
    const params = {
      page: userPage.value,
      size: userPageSize.value
    }
    if (userSearchKeyword.value.trim()) {
      params.keyword = userSearchKeyword.value.trim()
    }
    if (activeUserCategory.value !== 'ALL') {
      params.role = activeUserCategory.value
    }

    const res = await adminApi.getUsers(params)
    const pageData = res?.data || res || {}
    const items = pageData.items || (Array.isArray(pageData) ? pageData : [])
    users.value = items.map(u => ({
      ...u,
      isSelf: isSelfUser(u)
    }))
    userTotalElements.value = pageData.totalElements ?? users.value.length
    userTotalPages.value = pageData.totalPages ?? Math.max(1, Math.ceil(userTotalElements.value / userPageSize.value))
  } catch (err) {
    usersError.value = err?.message || 'Không thể tải danh sách người dùng từ máy chủ Backend'
    users.value = []
    userTotalElements.value = 0
  } finally {
    isLoadingUsers.value = false
  }
}

function onUserPageChange(newPage) {
  userPage.value = newPage
  fetchUsers()
}

function handleSearchUsers() {
  userPage.value = 0
  fetchUsers()
}

function handleCategoryChange(cat) {
  activeUserCategory.value = cat
  userPage.value = 0
  fetchUsers()
}

onMounted(() => {
  fetchRoles()
  fetchUsers()
})

// User modal (Create / Edit)
const isUserModalOpen = ref(false)
const isSavingUser = ref(false)
const editingUser = ref(null)
const userForm = ref({
  username: '',
  fullName: '',
  email: '',
  phone: '',
  password: '',
  category: 'SYSTEM',
  role: 'ROLE_ACCOUNTANT'
})
const userFormError = ref('')

const availableRolesForSelectedCategory = computed(() => {
  const cat = userForm.value.category
  return systemRoles.value.filter(r => r.category === cat)
})

function onUserFormCategoryChange(val) {
  if (typeof val === 'string') {
    userForm.value.category = val
  }
  const matching = availableRolesForSelectedCategory.value
  if (matching.length > 0) {
    userForm.value.role = matching[0].code
  }
}

function openCreateUserModal(defaultCat = null) {
  editingUser.value = null
  userFormError.value = ''
  const cat = defaultCat && defaultCat !== 'ALL' ? defaultCat : (activeUserCategory.value !== 'ALL' ? activeUserCategory.value : 'SYSTEM')
  const firstRole = systemRoles.value.find(r => r.category === cat)?.code || 'ROLE_CUSTOMER'
  userForm.value = {
    username: '',
    fullName: '',
    email: '',
    phone: '',
    password: '',
    category: cat,
    role: firstRole
  }
  isUserModalOpen.value = true
}

function openEditUserModal(user) {
  if (user.role === 'ROLE_ADMIN' && !isSuperAdmin.value) {
    notify('Nhân sự mang Custom Role không được phép chỉnh sửa tài khoản Super Admin (SUPER_ADMIN_PROTECTED)', 'error')
    return
  }
  editingUser.value = user
  userFormError.value = ''
  const cat = user.category || getRoleInfo(user.role).category
  userForm.value = {
    username: user.username,
    fullName: user.fullName,
    email: user.email,
    phone: user.phone || '',
    password: '',
    category: cat,
    role: user.role
  }
  isUserModalOpen.value = true
}

function closeUserModal() {
  isUserModalOpen.value = false
  editingUser.value = null
}

async function handleSaveUser() {
  userFormError.value = ''
  if (!userForm.value.fullName.trim() || !userForm.value.email.trim()) {
    userFormError.value = 'Vui lòng nhập đầy đủ Họ tên và Email hợp lệ'
    return
  }

  if (userForm.value.role === 'ROLE_ADMIN' && !isSuperAdmin.value) {
    userFormError.value = 'Chỉ Super Admin (ROLE_ADMIN) mới có quyền tạo hoặc gán quyền ROLE_ADMIN'
    return
  }

  isSavingUser.value = true
  try {
    if (!editingUser.value) {
      if (!userForm.value.username.trim() || userForm.value.username.trim().length < 3) {
        throw new Error('Tên đăng nhập (Username) phải từ 3 ký tự trở lên')
      }
      if (!userForm.value.password || userForm.value.password.length < 6) {
        throw new Error('Mật khẩu khởi tạo phải tối thiểu 6 ký tự')
      }

      await adminApi.createUser({
        username: userForm.value.username.trim(),
        fullName: userForm.value.fullName.trim(),
        email: userForm.value.email.trim(),
        phone: userForm.value.phone.trim(),
        password: userForm.value.password,
        role: userForm.value.role
      })

      notify(`Đã tạo tài khoản @${userForm.value.username.trim()} thành công!`)
      closeUserModal()
      await fetchUsers()
    } else {
      if (isSelfUser(editingUser.value) && userForm.value.role !== editingUser.value.role) {
        throw new Error('Không thể tự hạ quyền hoặc đổi Role của chính tài khoản đang đăng nhập (ADMIN_CANNOT_DEMOTE_SELF)')
      }

      await adminApi.updateUser(editingUser.value.id, {
        fullName: userForm.value.fullName.trim(),
        email: userForm.value.email.trim(),
        phone: userForm.value.phone.trim(),
        role: userForm.value.role
      })

      notify(`Đã cập nhật thông tin tài khoản @${editingUser.value.username}`)
      closeUserModal()
      await fetchUsers()
    }
  } catch (err) {
    userFormError.value = err?.message || 'Lỗi khi lưu thông tin người dùng'
  } finally {
    isSavingUser.value = false
  }
}

async function toggleUserLock(user) {
  if (isSelfUser(user)) {
    notify('Không thể tự khóa tài khoản của chính mình (ADMIN_CANNOT_LOCK_SELF)', 'error')
    return
  }
  if (user.role === 'ROLE_ADMIN' && !isSuperAdmin.value) {
    notify('Không được phép khóa tài khoản Super Admin (SUPER_ADMIN_PROTECTED)', 'error')
    return
  }

  const targetStatus = user.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE'
  try {
    await adminApi.updateUserStatus(user.id, targetStatus)
    notify(
      targetStatus === 'ACTIVE'
        ? `Đã mở khóa tài khoản @${user.username}`
        : `Đã khóa tài khoản @${user.username}`
    )
    await fetchUsers()
  } catch (err) {
    notify(err?.message || 'Lỗi khi cập nhật trạng thái tài khoản', 'error')
  }
}

const userToDelete = ref(null)
const isConfirmDeleteUserOpen = ref(false)
const isDeletingUser = ref(false)

function openDeleteUserModal(user) {
  if (isSelfUser(user)) {
    notify('Không thể tự xóa tài khoản quản trị đang đăng nhập (ADMIN_CANNOT_DELETE_SELF)', 'error')
    return
  }
  if (user.role === 'ROLE_ADMIN' && !isSuperAdmin.value) {
    notify('Không được phép xóa tài khoản Super Admin (SUPER_ADMIN_PROTECTED)', 'error')
    return
  }
  userToDelete.value = user
  isConfirmDeleteUserOpen.value = true
}

async function confirmDeleteUser() {
  if (!userToDelete.value) return
  isDeletingUser.value = true
  try {
    await adminApi.deleteUser(userToDelete.value.id)
    notify(`Đã xóa tài khoản @${userToDelete.value.username} khỏi hệ thống`)
    isConfirmDeleteUserOpen.value = false
    userToDelete.value = null
    await fetchUsers()
  } catch (err) {
    notify(err?.message || 'Lỗi khi xóa tài khoản', 'error')
  } finally {
    isDeletingUser.value = false
  }
}

const userForPasswordReset = ref(null)
const isResetPasswordOpen = ref(false)
const isResettingPassword = ref(false)
const newPasswordInput = ref('')
const passwordResetError = ref('')

function openResetPasswordModal(user) {
  if (user.role === 'ROLE_ADMIN' && !isSuperAdmin.value) {
    notify('Không được phép đặt lại mật khẩu của tài khoản Super Admin (SUPER_ADMIN_PROTECTED)', 'error')
    return
  }
  userForPasswordReset.value = user
  newPasswordInput.value = ''
  passwordResetError.value = ''
  isResetPasswordOpen.value = true
}

async function handleConfirmResetPassword() {
  passwordResetError.value = ''
  if (!newPasswordInput.value || newPasswordInput.value.length < 6) {
    passwordResetError.value = 'Mật khẩu mới phải tối thiểu 6 ký tự'
    return
  }

  isResettingPassword.value = true
  try {
    await adminApi.resetUserPassword(userForPasswordReset.value.id, newPasswordInput.value)
    notify(`Đã đặt lại mật khẩu thành công cho tài khoản @${userForPasswordReset.value.username}`)
    isResetPasswordOpen.value = false
    userForPasswordReset.value = null
  } catch (err) {
    passwordResetError.value = err?.message || 'Lỗi khi đặt lại mật khẩu'
  } finally {
    isResettingPassword.value = false
  }
}

const userColumns = [
  {
    accessorKey: 'username',
    header: 'Người Dùng',
    cell: ({ row }) => {
      const u = row.original
      const self = isSelfUser(u)
      return h('div', { class: 'space-y-0.5' }, [
        h('div', { class: 'flex items-center gap-1.5' }, [
          h('span', { class: 'font-mono font-bold text-foreground text-xs' }, `@${u.username}`),
          self ? h(Badge, { variant: 'outline', class: 'border-primary/40 bg-primary/10 text-primary text-[11px] px-1 py-0 font-bold whitespace-nowrap shrink-0', 'data-testid': 'self-admin-guard' }, () => 'Tài khoản hiện tại (Không thể tự khóa)') : null
        ]),
        h('span', { class: 'text-[12px] text-muted-foreground block' }, u.email)
      ])
    }
  },
  {
    accessorKey: 'fullName',
    header: 'Họ Tên & Liên Hệ',
    cell: ({ row }) => {
      const u = row.original
      return h('div', { class: 'space-y-0.5' }, [
        h('span', { class: 'font-semibold text-foreground text-xs block' }, u.fullName),
        h('span', { class: 'font-mono text-[12px] text-muted-foreground block' }, u.phone || '—')
      ])
    }
  },
  {
    accessorKey: 'category',
    header: 'Phân Mục',
    cell: ({ row }) => {
      const cat = row.original.category || 'SYSTEM'
      const label = cat === 'CUSTOMER' ? 'Khách hàng' : cat === 'OPERATOR' ? 'Chủ xe' : 'Hệ thống'
      const variantClass = cat === 'CUSTOMER'
        ? 'bg-status-info-bg text-status-info border-status-info/25'
        : cat === 'OPERATOR'
        ? 'bg-status-success-bg text-status-success border-status-success/25'
        : 'bg-purple-500/10 text-purple-700 dark:text-purple-300 border-purple-500/30'

      return h(Badge, { variant: 'outline', class: `${variantClass} font-semibold text-[12px] whitespace-nowrap shrink-0` }, () => label)
    }
  },
  {
    accessorKey: 'role',
    header: 'Vai Trò (Role)',
    cell: ({ row }) => {
      const roleCode = row.original.role
      const meta = getRoleInfo(roleCode)
      return h('div', { class: 'space-y-0.5' }, [
        h('span', { class: 'font-mono text-[12px] font-bold text-foreground block' }, roleCode),
        h('span', { class: 'text-[12px] text-muted-foreground block' }, meta.name)
      ])
    }
  },
  {
    accessorKey: 'status',
    header: 'Trạng Thái',
    cell: ({ row }) => {
      const status = row.original.status || 'ACTIVE'
      return h(StatusBadge, { status })
    }
  },
  {
    id: 'actions',
    header: () => h('div', { class: 'text-right' }, 'Thao Tác'),
    cell: ({ row }) => {
      const u = row.original
      const self = isSelfUser(u)

      return h('div', { class: 'flex items-center justify-end gap-1.5' }, [
        h(
          Button,
          {
            variant: 'ghost',
            size: 'sm',
            class: 'h-8 w-8 p-0',
            'data-testid': `btn-edit-user-${u.username}`,
            onClick: () => openEditUserModal(u)
          },
          () => h(Pencil, { class: 'h-3.5 w-3.5' })
        ),
        h(
          Button,
          {
            variant: 'ghost',
            size: 'sm',
            class: 'h-8 w-8 p-0',
            disabled: self,
            'data-testid': `btn-toggle-lock-${u.username}`,
            onClick: () => toggleUserLock(u)
          },
          () => h(u.status === 'LOCKED' ? Unlock : Lock, { class: 'h-3.5 w-3.5' })
        ),
        h(
          DropdownMenu,
          {},
          {
            default: () => [
              h(DropdownMenuTrigger, { asChild: true }, () =>
                h(Button, { variant: 'ghost', size: 'sm', class: 'h-8 w-8 p-0', 'data-testid': `btn-more-actions-${u.username}` }, () =>
                  h(MoreHorizontal, { class: 'h-3.5 w-3.5' })
                )
              ),
              h(DropdownMenuContent, { align: 'end', class: 'w-44' }, () => [
                h(
                  DropdownMenuItem,
                  {
                    onClick: () => openResetPasswordModal(u),
                    class: 'cursor-pointer'
                  },
                  () => [h(KeyRound, { class: 'h-3.5 w-3.5 mr-2' }), 'Đặt lại mật khẩu']
                ),
                h(DropdownMenuSeparator),
                h(
                  DropdownMenuItem,
                  {
                    disabled: self,
                    onClick: () => openDeleteUserModal(u),
                    class: 'text-destructive focus:bg-destructive/10 cursor-pointer'
                  },
                  () => [h(Trash2, { class: 'h-3.5 w-3.5 mr-2' }), 'Xóa người dùng']
                )
              ])
            ]
          }
        )
      ])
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
          Quản Lý Người Dùng
        </h1>
        <p class="text-xs text-muted-foreground mt-1">
          Quản lý tài khoản khách hàng, đối tác nhà xe và nhân sự quản trị hệ thống.
        </p>
      </div>
    </div>

    <!-- Toolbar & Category filters -->
    <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div class="flex items-center gap-1.5 flex-wrap">
        <Button
          size="sm"
          :variant="activeUserCategory === 'ALL' ? 'default' : 'outline'"
          class="h-8 text-xs font-semibold"
          data-testid="category-tab-ALL"
          @click="handleCategoryChange('ALL')"
        >
          Tất cả
        </Button>
        <Button
          size="sm"
          :variant="activeUserCategory === 'CUSTOMER' ? 'default' : 'outline'"
          class="h-8 text-xs font-semibold"
          data-testid="category-tab-CUSTOMER"
          @click="handleCategoryChange('CUSTOMER')"
        >
          Khách hàng
        </Button>
        <Button
          size="sm"
          :variant="activeUserCategory === 'OPERATOR' ? 'default' : 'outline'"
          class="h-8 text-xs font-semibold"
          data-testid="category-tab-OPERATOR"
          @click="handleCategoryChange('OPERATOR')"
        >
          Chủ xe
        </Button>
        <Button
          size="sm"
          :variant="activeUserCategory === 'SYSTEM' ? 'default' : 'outline'"
          class="h-8 text-xs font-semibold"
          data-testid="category-tab-SYSTEM"
          @click="handleCategoryChange('SYSTEM')"
        >
          Phía hệ thống
        </Button>
      </div>

      <div class="flex items-center gap-2">
        <div class="relative w-full sm:w-64">
          <Search class="w-3.5 h-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
          <Input
            v-model="userSearchKeyword"
            placeholder="Tìm username, email, họ tên..."
            class="h-8 pl-8 text-xs"
            data-testid="input-user-search"
            @keydown.enter="handleSearchUsers"
          />
        </div>
        <Button
          v-if="hasPermission('USER_CREATE_UPDATE_DELETE')"
          size="sm"
          class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs"
          data-testid="btn-open-create-user"
          @click="openCreateUserModal(null)"
        >
          <Plus class="w-3.5 h-3.5" />
          <span>Thêm</span>
        </Button>
      </div>
    </div>

    <!-- Error State -->
    <Alert v-if="usersError" variant="destructive">
      <AlertCircle class="h-4 w-4" />
      <AlertTitle>Lỗi tải danh sách người dùng</AlertTitle>
      <AlertDescription class="flex items-center justify-between text-xs mt-1">
        <span>{{ usersError }}</span>
        <Button size="sm" variant="outline" class="h-6 px-2 text-xs bg-background text-foreground" @click="fetchUsers">
          Thử lại
        </Button>
      </AlertDescription>
    </Alert>

    <!-- Users DataTable -->
    <DataTable
      :columns="userColumns"
      :data="users"
      :loading="isLoadingUsers"
      :page-size="userPageSize"
      :manual-pagination="true"
      :page-index="userPage"
      :page-count="userTotalPages"
      :total-elements="userTotalElements"
      :get-row-id="(row) => String(row.id || row.username)"
      empty-text="Không tìm thấy người dùng nào phù hợp."
      @update:page-index="onUserPageChange"
    />

    <!-- Create/Edit User Dialog -->
    <Dialog v-model:open="isUserModalOpen">
      <DialogContent class="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{{ editingUser ? 'Chỉnh Sửa Người Dùng' : 'Tạo Tài Khoản Mới' }}</DialogTitle>
          <DialogDescription class="text-xs">
            {{ editingUser ? `Cập nhật thông tin cho tài khoản @${editingUser.username}` : 'Điền đầy đủ thông tin để khởi tạo tài khoản trong hệ thống.' }}
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="userFormError" variant="destructive" class="py-2 text-xs">
          <AlertCircle class="h-4 w-4" />
          <AlertDescription>{{ userFormError }}</AlertDescription>
        </Alert>

        <form @submit.prevent="handleSaveUser" class="space-y-3 text-xs">
          <div class="space-y-1">
            <label class="block font-semibold text-foreground">
              Tên đăng nhập (Username) <span v-if="!editingUser" class="text-destructive">*</span>
            </label>
            <Input
              v-model="userForm.username"
              placeholder="VD: nguyenvanan"
              :disabled="Boolean(editingUser) || isSavingUser"
              class="h-8 text-xs font-mono"
              data-testid="input-username"
            />
          </div>

          <div class="space-y-1">
            <label class="block font-semibold text-foreground">
              Họ và tên <span class="text-destructive">*</span>
            </label>
            <Input
              v-model="userForm.fullName"
              placeholder="VD: Nguyễn Văn An"
              :disabled="isSavingUser"
              class="h-8 text-xs"
              data-testid="input-fullname"
            />
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div class="space-y-1">
              <label class="block font-semibold text-foreground">
                Email <span class="text-destructive">*</span>
              </label>
              <Input
                v-model="userForm.email"
                type="email"
                placeholder="an.nguyen@example.com"
                :disabled="isSavingUser"
                class="h-8 text-xs font-mono"
                data-testid="input-email"
              />
            </div>

            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Số điện thoại</label>
              <Input
                v-model="userForm.phone"
                placeholder="0912345678"
                :disabled="isSavingUser"
                class="h-8 text-xs font-mono"
                data-testid="input-phone"
              />
            </div>
          </div>

          <div v-if="!editingUser" class="space-y-1">
            <label class="block font-semibold text-foreground">
              Mật khẩu khởi tạo <span class="text-destructive">*</span>
            </label>
            <PasswordInput
              v-model="userForm.password"
              placeholder="Tối thiểu 6 ký tự"
              :disabled="isSavingUser"
              class="h-8 text-xs"
              data-testid="input-password"
            />
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Phân mục</label>
              <Select
                :model-value="userForm.category"
                :disabled="isSavingUser"
                @update:model-value="onUserFormCategoryChange"
              >
                <SelectTrigger class="h-8 text-xs" data-testid="select-user-category">
                  <SelectValue placeholder="Chọn phân mục" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="CUSTOMER">Khách hàng</SelectItem>
                  <SelectItem value="OPERATOR">Chủ xe</SelectItem>
                  <SelectItem value="SYSTEM">Phía hệ thống</SelectItem>
                </SelectContent>
              </Select>
            </div>

            <div class="space-y-1">
              <label class="block font-semibold text-foreground">Vai trò (Role)</label>
              <Select
                v-model="userForm.role"
                :disabled="isSavingUser"
              >
                <SelectTrigger class="h-8 text-xs font-mono" data-testid="select-user-role">
                  <SelectValue placeholder="Chọn vai trò" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem
                    v-for="role in availableRolesForSelectedCategory"
                    :key="role.code"
                    :value="role.code"
                  >
                    {{ role.name }} ({{ role.code }})
                  </SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>

          <DialogFooter class="pt-3">
            <Button type="button" variant="outline" size="sm" class="h-8 text-xs" :disabled="isSavingUser" @click="closeUserModal">
              Hủy
            </Button>
            <Button type="submit" size="sm" class="h-8 text-xs" :disabled="isSavingUser" data-testid="btn-save-user" @click.prevent="handleSaveUser">
              <RefreshCw v-if="isSavingUser" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
              <span>{{ isSavingUser ? 'Đang lưu...' : (editingUser ? 'Cập nhật' : 'Tạo mới') }}</span>
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>

    <!-- Reset Password Dialog -->
    <Dialog v-model:open="isResetPasswordOpen">
      <DialogContent class="sm:max-w-sm">
        <DialogHeader>
          <DialogTitle>Đặt Lại Mật Khẩu</DialogTitle>
          <DialogDescription class="text-xs">
            Cấp lại mật khẩu mới cho tài khoản <strong class="font-mono text-foreground">@{{ userForPasswordReset?.username }}</strong>.
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="passwordResetError" variant="destructive" class="py-2 text-xs">
          <AlertCircle class="h-4 w-4" />
          <AlertDescription>{{ passwordResetError }}</AlertDescription>
        </Alert>

        <form @submit.prevent="handleConfirmResetPassword" class="space-y-3 text-xs">
          <div class="space-y-1">
            <label class="block font-semibold text-foreground">
              Mật khẩu mới <span class="text-destructive">*</span>
            </label>
            <PasswordInput
              v-model="newPasswordInput"
              placeholder="Tối thiểu 6 ký tự"
              :disabled="isResettingPassword"
              class="h-8 text-xs"
              data-testid="input-new-password"
            />
          </div>

          <DialogFooter class="pt-2">
            <Button type="button" variant="outline" size="sm" class="h-8 text-xs" :disabled="isResettingPassword" @click="isResetPasswordOpen = false">
              Hủy
            </Button>
            <Button type="submit" size="sm" class="h-8 text-xs" :disabled="isResettingPassword" data-testid="btn-confirm-reset-pwd" @click.prevent="handleConfirmResetPassword">
              <RefreshCw v-if="isResettingPassword" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
              <span>{{ isResettingPassword ? 'Đang cập nhật...' : 'Xác nhận' }}</span>
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>

    <!-- Delete User AlertDialog -->
    <AlertDialog v-model:open="isConfirmDeleteUserOpen">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2">
            <AlertTriangle class="w-5 h-5 text-destructive" />
            <span>Xác nhận xóa người dùng</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2">
            Bạn có chắc chắn muốn xóa tài khoản <strong class="font-mono text-foreground">@{{ userToDelete?.username }}</strong>? Hành động này không thể hoàn tác.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isDeletingUser" @click="isConfirmDeleteUserOpen = false">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isDeletingUser"
            @click="confirmDeleteUser"
          >
            {{ isDeletingUser ? 'Đang xóa...' : 'Xác nhận xóa' }}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </div>
</template>
