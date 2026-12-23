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
  MoreHorizontal,
  RotateCcw,
  UserCog,
  Loader2
} from 'lucide-vue-next'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import BulkActionBar from '@/shared/components/BulkActionBar.vue'
import BulkResultDialog from '@/shared/components/BulkResultDialog.vue'
import { Button } from '@/components/ui/button'
import { Input, PasswordInput } from '@/components/ui/input'
import { Badge } from '@/components/ui/badge'
import { Checkbox } from '@/components/ui/checkbox'
import DataTable from '@/components/ui/table/DataTable.vue'
import {
  Table,
  TableHeader,
  TableHead,
  TableBody,
  TableRow,
  TableCell
} from '@/components/ui/table'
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
const activeTab = ref('ACTIVE')
const users = ref([])
const isLoadingUsers = ref(false)
const usersError = ref(null)
const userPage = ref(0)
const userPageSize = ref(10)
const userTotalElements = ref(0)
const userTotalPages = ref(1)

const activeUserCategory = ref('ALL')
const userSearchKeyword = ref('')

// Trash & Bulk Selection State
const userTableRef = ref(null)
const selectedActiveUsers = ref([])
const trashedUsers = ref([])
const isLoadingTrashed = ref(false)
const trashedError = ref(null)
const selectedTrashUserIds = ref([])
const isBulkMutating = ref(false)
const bulkResultOpen = ref(false)
const bulkResultTitle = ref('Kết quả xử lý hàng loạt')
const bulkResultData = ref(null)
const isBulkSoftDeleteOpen = ref(false)
const hardDeleteTarget = ref(null)
const isBulkHardDeleteOpen = ref(false)
const isBulkRoleModalOpen = ref(false)
const bulkRoleSelected = ref('ROLE_CUSTOMER')
const bulkRoleError = ref('')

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

function isUserUnselectable(u) {
  if (!u) return true
  if (isSelfUser(u)) return true
  if (u.role === 'ROLE_ADMIN' && !isSuperAdmin.value) return true
  return false
}

function onUserSelectionChange(rows) {
  selectedActiveUsers.value = (rows || []).filter(u => !isUserUnselectable(u))
}

const selectedActiveUserIds = computed(() => {
  return selectedActiveUsers.value
    .filter(u => !isSelfUser(u))
    .map(u => Number(u.id))
    .filter(id => Number.isFinite(id))
})

function clearActiveSelection() {
  selectedActiveUsers.value = []
  userTableRef.value?.clearSelection?.()
}

async function fetchTrashedUsers() {
  if (!hasPermission('USER_VIEW')) return
  isLoadingTrashed.value = true
  trashedError.value = null
  try {
    const res = await adminApi.getTrashedUsers()
    const data = res?.data?.data !== undefined ? res.data.data : res?.data
    trashedUsers.value = Array.isArray(data) ? data : []
  } catch (err) {
    trashedError.value = err?.response?.data?.message || err?.message || 'Không thể tải danh sách người dùng trong thùng rác.'
    trashedUsers.value = []
  } finally {
    isLoadingTrashed.value = false
  }
}

function switchTab(tab) {
  activeTab.value = tab
  clearActiveSelection()
  selectedTrashUserIds.value = []
  if (tab === 'TRASH') {
    fetchTrashedUsers()
  } else {
    fetchUsers()
  }
}

const isAllTrashSelected = computed(() => {
  if (trashedUsers.value.length === 0) return false
  return trashedUsers.value.every(u => selectedTrashUserIds.value.includes(Number(u.id)))
})

function toggleSelectAllTrash(checked) {
  if (checked) {
    selectedTrashUserIds.value = trashedUsers.value.map(u => Number(u.id))
  } else {
    selectedTrashUserIds.value = []
  }
}

function toggleTrashUserSelection(u, checked) {
  const numId = Number(u.id)
  if (checked) {
    if (!selectedTrashUserIds.value.includes(numId)) {
      selectedTrashUserIds.value = [...selectedTrashUserIds.value, numId]
    }
  } else {
    selectedTrashUserIds.value = selectedTrashUserIds.value.filter(id => id !== numId)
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

async function handleBulkUserStatus(targetStatus) {
  if (!hasPermission('USER_STATUS_LOCK') || selectedActiveUserIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkUpdateUserStatus(selectedActiveUserIds.value, targetStatus)
    clearActiveSelection()
    showBulkResult(
      targetStatus === 'LOCKED' ? 'Kết quả khóa tài khoản hàng loạt' : 'Kết quả mở khóa tài khoản hàng loạt',
      res
    )
    await fetchUsers()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Lỗi khi cập nhật trạng thái hàng loạt.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

function openBulkRoleModal() {
  bulkRoleError.value = ''
  const firstAssignable = systemRoles.value.find(r => isSuperAdmin.value || r.code !== 'ROLE_ADMIN')
  bulkRoleSelected.value = firstAssignable?.code || 'ROLE_CUSTOMER'
  isBulkRoleModalOpen.value = true
}

async function executeBulkRoleAssign() {
  bulkRoleError.value = ''
  if (!hasPermission('USER_ROLE_ASSIGN') || selectedActiveUserIds.value.length === 0) return
  if (bulkRoleSelected.value === 'ROLE_ADMIN' && !isSuperAdmin.value) {
    bulkRoleError.value = 'Chỉ Super Admin mới có quyền gán ROLE_ADMIN.'
    return
  }
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkChangeUserRole(selectedActiveUserIds.value, bulkRoleSelected.value)
    isBulkRoleModalOpen.value = false
    clearActiveSelection()
    showBulkResult('Kết quả phân quyền hàng loạt', res)
    await fetchUsers()
  } catch (err) {
    bulkRoleError.value = err?.response?.data?.message || err?.message || 'Lỗi khi phân quyền hàng loạt.'
  } finally {
    isBulkMutating.value = false
  }
}

async function executeBulkSoftDeleteUsers() {
  if (!hasPermission('USER_CREATE_UPDATE_DELETE') || selectedActiveUserIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkSoftDeleteUsers(selectedActiveUserIds.value)
    isBulkSoftDeleteOpen.value = false
    clearActiveSelection()
    showBulkResult('Kết quả chuyển tài khoản vào thùng rác', res)
    await fetchUsers()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Lỗi khi xóa hàng loạt tài khoản.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function handleRestoreUser(u) {
  if (!hasPermission('USER_CREATE_UPDATE_DELETE')) return
  isBulkMutating.value = true
  try {
    const numId = Number(u.id)
    await adminApi.restoreUser(u.id)
    selectedTrashUserIds.value = selectedTrashUserIds.value.filter(id => id !== numId)
    notify(`Đã khôi phục tài khoản @${u.username}`)
    await fetchTrashedUsers()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Không thể khôi phục tài khoản.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function handleBulkRestoreUsers() {
  if (!hasPermission('USER_CREATE_UPDATE_DELETE') || selectedTrashUserIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkRestoreUsers(selectedTrashUserIds.value)
    selectedTrashUserIds.value = []
    showBulkResult('Kết quả khôi phục tài khoản', res)
    await fetchTrashedUsers()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Lỗi khi khôi phục hàng loạt tài khoản.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function executeHardDeleteUser() {
  if (!isSuperAdmin.value || !hardDeleteTarget.value) return
  isBulkMutating.value = true
  try {
    const numId = Number(hardDeleteTarget.value.id)
    await adminApi.hardDeleteUser(hardDeleteTarget.value.id)
    selectedTrashUserIds.value = selectedTrashUserIds.value.filter(id => id !== numId)
    notify(`Đã xóa vĩnh viễn tài khoản @${hardDeleteTarget.value.username}`)
    hardDeleteTarget.value = null
    await fetchTrashedUsers()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Không thể xóa vĩnh viễn tài khoản.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

async function executeBulkHardDeleteUsers() {
  if (!isSuperAdmin.value || selectedTrashUserIds.value.length === 0) return
  isBulkMutating.value = true
  try {
    const res = await adminApi.bulkHardDeleteUsers(selectedTrashUserIds.value)
    isBulkHardDeleteOpen.value = false
    selectedTrashUserIds.value = []
    showBulkResult('Kết quả xóa vĩnh viễn tài khoản', res)
    await fetchTrashedUsers()
  } catch (err) {
    notify(err?.response?.data?.message || err?.message || 'Lỗi khi xóa vĩnh viễn hàng loạt tài khoản.', 'error')
  } finally {
    isBulkMutating.value = false
  }
}

const userColumns = [
  {
    id: 'select',
    header: ({ table }) => {
      const selectableRows = table.getRowModel().rows.filter(r => !isUserUnselectable(r.original))
      const allSelected = selectableRows.length > 0 && selectableRows.every(r => r.getIsSelected())
      return h(Checkbox, {
        checked: allSelected,
        disabled: selectableRows.length === 0,
        'data-testid': 'select-all-users',
        'onUpdate:checked': (val) => {
          selectableRows.forEach(r => r.toggleSelected(Boolean(val)))
        }
      })
    },
    cell: ({ row }) => {
      const u = row.original
      const disabled = isUserUnselectable(u)
      return h(Checkbox, {
        checked: row.getIsSelected(),
        disabled,
        'data-testid': `select-user-${u.username}`,
        'onUpdate:checked': (val) => row.toggleSelected(Boolean(val))
      })
    }
  },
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
      <div class="flex items-center gap-2 flex-wrap">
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

        <div v-if="activeTab === 'ACTIVE'" class="flex items-center gap-1.5 flex-wrap">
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
      </div>

      <div class="flex items-center gap-2">
        <div v-if="activeTab === 'ACTIVE'" class="relative w-full sm:w-64">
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
          v-if="activeTab === 'ACTIVE' && hasPermission('USER_CREATE_UPDATE_DELETE')"
          size="sm"
          class="h-8 px-3 text-xs font-semibold gap-1 shadow-xs"
          data-testid="btn-open-create-user"
          @click="openCreateUserModal(null)"
        >
          <Plus class="w-3.5 h-3.5" />
          <span>Thêm</span>
        </Button>
        <Button
          v-if="activeTab === 'TRASH'"
          variant="outline"
          size="sm"
          class="h-8 px-3 text-xs font-semibold gap-1"
          :disabled="isLoadingTrashed"
          @click="fetchTrashedUsers"
        >
          <RefreshCw class="w-3.5 h-3.5" :class="{ 'animate-spin': isLoadingTrashed }" />
          <span>Làm mới</span>
        </Button>
      </div>
    </div>

    <!-- Bulk Action Bar -->
    <BulkActionBar
      :selected-count="activeTab === 'TRASH' ? selectedTrashUserIds.length : selectedActiveUserIds.length"
      item-label="người dùng"
      @clear="activeTab === 'TRASH' ? (selectedTrashUserIds = []) : clearActiveSelection()"
    >
      <template v-if="activeTab === 'ACTIVE'">
        <Button
          v-if="hasPermission('USER_STATUS_LOCK')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-lock-users"
          :disabled="isBulkMutating"
          @click="handleBulkUserStatus('LOCKED')"
        >
          <Lock class="w-3.5 h-3.5" />
          <span>Khóa</span>
        </Button>
        <Button
          v-if="hasPermission('USER_STATUS_LOCK')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-unlock-users"
          :disabled="isBulkMutating"
          @click="handleBulkUserStatus('ACTIVE')"
        >
          <Unlock class="w-3.5 h-3.5" />
          <span>Mở khóa</span>
        </Button>
        <Button
          v-if="hasPermission('USER_ROLE_ASSIGN')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-role-users"
          :disabled="isBulkMutating"
          @click="openBulkRoleModal"
        >
          <UserCog class="w-3.5 h-3.5" />
          <span>Gán Role</span>
        </Button>
        <Button
          v-if="hasPermission('USER_CREATE_UPDATE_DELETE')"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-soft-delete-users"
          :disabled="isBulkMutating"
          @click="isBulkSoftDeleteOpen = true"
        >
          <Trash2 class="w-3.5 h-3.5" />
          <span>Chuyển vào thùng rác</span>
        </Button>
      </template>
      <template v-else>
        <Button
          v-if="hasPermission('USER_CREATE_UPDATE_DELETE')"
          size="sm"
          variant="outline"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-restore-users"
          :disabled="isBulkMutating"
          @click="handleBulkRestoreUsers"
        >
          <RotateCcw class="w-3.5 h-3.5" />
          <span>Khôi phục</span>
        </Button>
        <Button
          v-if="isSuperAdmin"
          size="sm"
          variant="destructive"
          class="h-7 px-2.5 text-xs font-semibold gap-1"
          data-testid="btn-bulk-hard-delete-users"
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
      <Alert v-if="trashedError" variant="destructive">
        <AlertCircle class="h-4 w-4" />
        <AlertTitle>Lỗi tải thùng rác người dùng</AlertTitle>
        <AlertDescription class="flex items-center justify-between text-xs mt-1">
          <span>{{ trashedError }}</span>
          <Button size="sm" variant="outline" class="h-6 px-2 text-xs bg-background text-foreground" @click="fetchTrashedUsers">
            Thử lại
          </Button>
        </AlertDescription>
      </Alert>

      <div class="rounded-lg border border-border bg-card shadow-xs overflow-hidden">
        <div v-if="isLoadingTrashed" class="p-8 text-center text-xs text-muted-foreground">
          <Loader2 class="w-6 h-6 animate-spin mx-auto mb-2 text-primary" />
          Đang tải danh sách người dùng trong thùng rác...
        </div>
        <div v-else-if="trashedUsers.length === 0" class="p-8 text-center text-xs text-muted-foreground">
          Thùng rác trống. Không có tài khoản nào đã bị xóa mềm.
        </div>
        <div v-else class="overflow-x-auto">
          <Table>
            <TableHeader>
              <TableRow class="bg-muted/40 hover:bg-muted/40">
                <TableHead class="w-10 py-2.5">
                  <Checkbox
                    :checked="isAllTrashSelected"
                    data-testid="select-all-trash-users"
                    @update:checked="toggleSelectAllTrash"
                  />
                </TableHead>
                <TableHead class="text-xs font-semibold py-2.5">Người Dùng</TableHead>
                <TableHead class="text-xs font-semibold py-2.5">Họ Tên</TableHead>
                <TableHead class="text-xs font-semibold py-2.5">Vai Trò</TableHead>
                <TableHead class="text-xs font-semibold py-2.5 text-right">Thao Tác</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              <TableRow v-for="u in trashedUsers" :key="u.id" class="hover:bg-muted/30">
                <TableCell class="py-2.5">
                  <Checkbox
                    :checked="selectedTrashUserIds.includes(Number(u.id))"
                    :data-testid="`select-trash-user-${u.username}`"
                    @update:checked="(val) => toggleTrashUserSelection(u, val)"
                  />
                </TableCell>
                <TableCell class="text-xs">
                  <span class="font-mono font-bold text-foreground block">@{{ u.username }}</span>
                  <span class="text-[12px] text-muted-foreground">{{ u.email }}</span>
                </TableCell>
                <TableCell class="text-xs font-semibold text-foreground">
                  {{ u.fullName }}
                </TableCell>
                <TableCell class="text-xs font-mono text-muted-foreground">
                  {{ u.role }}
                </TableCell>
                <TableCell class="text-right space-x-1.5 whitespace-nowrap text-xs">
                  <Button
                    v-if="hasPermission('USER_CREATE_UPDATE_DELETE')"
                    size="sm"
                    variant="outline"
                    class="h-7 px-2 text-xs gap-1"
                    :disabled="isBulkMutating"
                    :data-testid="`btn-restore-user-${u.username}`"
                    @click="handleRestoreUser(u)"
                  >
                    <RotateCcw class="w-3 h-3" />
                    <span>Khôi phục</span>
                  </Button>
                  <Button
                    v-if="isSuperAdmin"
                    size="sm"
                    variant="destructive"
                    class="h-7 px-2 text-xs gap-1"
                    :disabled="isBulkMutating"
                    :data-testid="`btn-hard-delete-user-${u.username}`"
                    @click="hardDeleteTarget = u"
                  >
                    <Trash2 class="w-3 h-3" />
                    <span>Xóa vĩnh viễn</span>
                  </Button>
                </TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </div>
      </div>
    </template>

    <template v-else>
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
        ref="userTableRef"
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
        @update:selection="onUserSelectionChange"
      />
    </template>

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

    <!-- Bulk Role Assign Dialog -->
    <Dialog v-model:open="isBulkRoleModalOpen">
      <DialogContent class="sm:max-w-sm">
        <DialogHeader>
          <DialogTitle>Gán Vai Trò Hàng Loạt</DialogTitle>
          <DialogDescription class="text-xs">
            Thay đổi vai trò cho {{ selectedActiveUserIds.length }} tài khoản đã chọn (không bao gồm tài khoản của chính bạn).
          </DialogDescription>
        </DialogHeader>

        <Alert v-if="bulkRoleError" variant="destructive" class="py-2 text-xs">
          <AlertCircle class="h-4 w-4" />
          <AlertDescription>{{ bulkRoleError }}</AlertDescription>
        </Alert>

        <div class="space-y-2 py-2 text-xs">
          <label class="block font-semibold text-foreground">Vai trò mới (Role)</label>
          <Select v-model="bulkRoleSelected">
            <SelectTrigger class="h-8 text-xs font-mono" data-testid="select-bulk-user-role">
              <SelectValue placeholder="Chọn vai trò" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem
                v-for="role in systemRoles.filter(r => isSuperAdmin || r.code !== 'ROLE_ADMIN')"
                :key="role.code"
                :value="role.code"
              >
                {{ role.name }} ({{ role.code }})
              </SelectItem>
            </SelectContent>
          </Select>
        </div>

        <DialogFooter>
          <Button variant="outline" size="sm" class="h-8 text-xs" :disabled="isBulkMutating" @click="isBulkRoleModalOpen = false">
            Hủy
          </Button>
          <Button
            size="sm"
            class="h-8 text-xs"
            :disabled="isBulkMutating"
            data-testid="btn-confirm-bulk-role"
            @click="executeBulkRoleAssign"
          >
            <Loader2 v-if="isBulkMutating" class="w-3.5 h-3.5 mr-1.5 animate-spin" />
            Áp Dụng
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>

    <!-- Bulk Soft Delete AlertDialog -->
    <AlertDialog v-model:open="isBulkSoftDeleteOpen">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle class="flex items-center gap-2 text-destructive">
            <AlertTriangle class="w-5 h-5" />
            <span>Chuyển {{ selectedActiveUserIds.length }} tài khoản vào thùng rác?</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2">
            Các tài khoản được chọn sẽ bị xóa mềm và có thể khôi phục lại từ tab Thùng rác.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating" @click="isBulkSoftDeleteOpen = false">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isBulkMutating"
            @click="executeBulkSoftDeleteUsers"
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
            <span>Xóa vĩnh viễn người dùng</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2 space-y-1">
            <p>Bạn có chắc chắn muốn xóa vĩnh viễn tài khoản <strong class="font-mono text-foreground">@{{ hardDeleteTarget?.username }}</strong>?</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating" @click="hardDeleteTarget = null">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isBulkMutating"
            data-testid="confirm-hard-delete-user"
            @click="executeHardDeleteUser"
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
            <span>Xóa vĩnh viễn {{ selectedTrashUserIds.length }} tài khoản?</span>
          </AlertDialogTitle>
          <AlertDialogDescription class="text-xs mt-2 space-y-1">
            <p>Dữ liệu của các tài khoản được chọn sẽ bị xóa hoàn toàn khỏi cơ sở dữ liệu.</p>
            <p class="text-destructive font-medium">Hành động này không thể hoàn tác!</p>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel :disabled="isBulkMutating" @click="isBulkHardDeleteOpen = false">Hủy</AlertDialogCancel>
          <Button
            variant="destructive"
            :disabled="isBulkMutating"
            data-testid="confirm-bulk-hard-delete-users"
            @click="executeBulkHardDeleteUsers"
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
