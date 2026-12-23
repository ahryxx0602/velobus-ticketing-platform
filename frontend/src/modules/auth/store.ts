import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { authApi } from './api'
import { setHttpClientPreviewRole } from '@/shared/api/httpClient'
import { findFirstAuthorizedAdminRoute } from '@/modules/admin/config/admin-navigation'
import { ADMIN_PERMISSION_MODULES, ALL_ADMIN_PERMISSION_CODES } from '@/types/rbac'

/**
 * Danh mục chuẩn 8 Modules & 28 API Permissions của hệ thống Quản trị (/admin)
 * Đồng bộ 1:1 với AdminPermissionCatalog.java ở Backend
 */
export { ADMIN_PERMISSION_MODULES, ALL_ADMIN_PERMISSION_CODES }

/**
 * Giải mã Base64URL JWT payload an toàn chống lỗi cú pháp và kiểm tra hạn sử dụng
 */
export function parseJwt(token: string | null | undefined): Record<string, any> | null {
  if (!token || typeof token !== 'string') return null
  try {
    const parts = token.split('.')
    if (parts.length !== 3) return null
    let base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/')
    base64 = base64.padEnd(base64.length + (4 - (base64.length % 4)) % 4, '=')
    
    const jsonPayload = decodeURIComponent(
      atob(base64)
        .split('')
        .map(c => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2))
        .join('')
    )
    const payload = JSON.parse(jsonPayload)

    // Xác thực cấu trúc payload là plain object hợp lệ
    if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
      return null
    }

    // Kiểm tra thời hạn token chặt chẽ (bảo vệ chống exp = 0, exp không phải number, exp quá khứ)
    if (payload.exp !== undefined) {
      if (typeof payload.exp !== 'number' || Number.isNaN(payload.exp) || payload.exp * 1000 <= Date.now()) {
        return null
      }
    }

    return payload
  } catch (e) {
    return null
  }
}

function safeGetStorage(key: string): string | null {
  try {
    if (typeof localStorage !== 'undefined' && typeof localStorage.getItem === 'function') {
      return localStorage.getItem(key)
    }
  } catch (_) {}
  return null
}

function safeSetStorage(key: string, val: string): void {
  try {
    if (typeof localStorage !== 'undefined' && typeof localStorage.setItem === 'function') {
      localStorage.setItem(key, val)
    }
  } catch (_) {}
}

function safeRemoveStorage(key: string): void {
  try {
    if (typeof localStorage !== 'undefined' && typeof localStorage.removeItem === 'function') {
      localStorage.removeItem(key)
    }
  } catch (_) {}
}

// FE-LOW-01: Module-level singleton listener references to prevent duplicate window listeners
// across Pinia store re-creations (HMR / test suites).
let activeUnauthorizedHandler: (() => void) | null = null
let activeForbiddenHandler: (() => void) | null = null
let activeStorageHandler: ((event: StorageEvent) => void) | null = null

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(safeGetStorage('velobus_access_token') || '')
  let initialUser: any = null
  try {
    initialUser = JSON.parse(safeGetStorage('velobus_user') || 'null')
  } catch (e) {
    initialUser = null
  }
  const user = ref<any>(initialUser)

  // State phục vụ chế độ "⚡ Xem thử giao diện với Role này (Preview Role)" của Super Admin (FE-STATE-002: Memory-Only)
  const previewRole = ref<any>(null)
  setHttpClientPreviewRole(null)
  safeRemoveStorage('velobus_preview_role')

  // FE-SEC-002, FE-SEC-003 & FE-STATE-001: Quyền thực tế đồng bộ từ GET /api/v1/auth/me kèm Single-Flight & Session Epoch Guard
  const liveProfile = ref<any>(null)
  const permissionCatalog = ref<any[]>([...ADMIN_PERMISSION_MODULES])
  let sessionEpoch = 0
  let inflightRefreshPromise: Promise<any> | null = null

  // Single Source of Truth cho JWT payload
  const jwtPayload = computed(() => parseJwt(token.value))
  const isAuthenticated = computed<boolean>(() => Boolean(token.value && jwtPayload.value))

  // Trích xuất vai trò ưu tiên từ liveProfile (nếu đã gọi /auth/me) hoặc JWT payload
  const role = computed<string>(() => {
    if (!isAuthenticated.value) return 'GUEST'
    return liveProfile.value?.role || jwtPayload.value?.role || 'GUEST'
  })

  const customRole = computed<string>(() => {
    if (!isAuthenticated.value) return 'GUEST'
    if (previewRole.value?.code) return previewRole.value.code
    return liveProfile.value?.customRole || jwtPayload.value?.customRole || role.value
  })

  const roleName = computed<string>(() => {
    if (!isAuthenticated.value) return 'Khách vãng lai'
    if (previewRole.value?.name) return previewRole.value.name
    return liveProfile.value?.roleName || jwtPayload.value?.roleName || customRole.value
  })

  const isAdmin = computed<boolean>(() => role.value === 'ROLE_ADMIN')
  const isOperator = computed<boolean>(() => role.value === 'ROLE_OPERATOR')
  const isCustomer = computed<boolean>(() => role.value === 'ROLE_CUSTOMER')

  /**
   * PC-01: Chỉ coi là Super Admin khi role === 'ROLE_ADMIN', không ở chế độ preview,
   * và (customRole không khai báo hoặc customRole === 'ROLE_ADMIN').
   * Nếu customRole khác 'ROLE_ADMIN' (VD: ROLE_INTERN có permissions = []), tuyệt đối KHÔNG phải Super Admin!
   */
  const isSuperAdmin = computed<boolean>(() => {
    if (!isAdmin.value) return false
    if (previewRole.value) return previewRole.value.code === 'ROLE_ADMIN'
    const claimCustomRole = liveProfile.value?.customRole || jwtPayload.value?.customRole
    return !claimCustomRole || claimCustomRole === 'ROLE_ADMIN'
  })

  const permissions = computed<string[]>(() => {
    if (!isAdmin.value) return []
    if (isSuperAdmin.value) return ALL_ADMIN_PERMISSION_CODES
    if (previewRole.value) {
      return Array.isArray(previewRole.value.permissions) ? previewRole.value.permissions : []
    }
    if (Array.isArray(liveProfile.value?.permissions)) {
      return liveProfile.value.permissions
    }
    const claimPerms = jwtPayload.value?.permissions
    return Array.isArray(claimPerms) ? claimPerms : []
  })

  function hasPermission(code?: string | null): boolean {
    if (!isAdmin.value || !code || typeof code !== 'string') return false
    if (isSuperAdmin.value) return true
    return permissions.value.includes(code)
  }

  function hasAnyPermission(codes?: string[] | null): boolean {
    if (!isAdmin.value || !codes || !Array.isArray(codes) || codes.length === 0) return false
    if (isSuperAdmin.value) return true
    return codes.some(c => permissions.value.includes(c))
  }

  function startRolePreview(targetRole: any): void {
    if (!targetRole) return
    previewRole.value = {
      code: targetRole.code,
      name: targetRole.name,
      permissions: Array.isArray(targetRole.permissions) ? [...targetRole.permissions] : []
    }
    // FE-SEC-005 & FE-STATE-002: Memory-Only Preview (không ghi xuống localStorage để tránh lỗi kẹt chặn ghi sau khi F5)
    setHttpClientPreviewRole(targetRole.code)
  }

  function stopRolePreview(): void {
    previewRole.value = null
    setHttpClientPreviewRole(null)
    safeRemoveStorage('velobus_preview_role')
  }

  /**
   * FE-SEC-002, BE-SEC-007 & FE-STATE-001:
   * Đồng bộ lại thông tin role & permissions mới nhất từ GET /api/v1/auth/me:
   * - Single-Flight Deduplication: nhiều sự kiện 403 đồng thời chỉ dùng chung 1 request /auth/me.
   * - Session Epoch Guard: nếu user logout hoặc đổi tài khoản khi request đang bay, phản hồi cũ sẽ bị bỏ qua.
   * - Fixed-Expiry Session: không phát hành hay ghi đè accessToken.
   */
  async function refreshProfile(): Promise<any> {
    if (!isAuthenticated.value) return null
    if (inflightRefreshPromise) {
      return inflightRefreshPromise
    }

    const capturedEpoch = sessionEpoch
    const capturedToken = token.value

    inflightRefreshPromise = (async () => {
      try {
        const res = await authApi.getMe()
        if (capturedEpoch !== sessionEpoch || capturedToken !== token.value || !isAuthenticated.value) {
          return null
        }
        if (res?.data) {
          liveProfile.value = {
            role: res.data.role,
            customRole: res.data.customRole,
            roleName: res.data.roleName,
            permissions: Array.isArray(res.data.permissions) ? res.data.permissions : []
          }
          return liveProfile.value
        }
      } catch (_) {
        // Giữ nguyên state hiện tại nếu mất mạng tạm thời; nếu 401 thì httpClient đã tự động logout
      } finally {
        inflightRefreshPromise = null
      }
      return null
    })()

    return inflightRefreshPromise
  }

  /**
   * FE-SEC-003: Đồng bộ danh mục 7 Modules x 26 Permissions từ Backend API
   */
  function syncPermissionCatalog(modulesFromApi: any): void {
    if (Array.isArray(modulesFromApi) && modulesFromApi.length > 0) {
      permissionCatalog.value = modulesFromApi
    }
  }

  /**
   * PC-07: Tìm trang /admin/* đầu tiên mà nhân sự hệ thống có quyền xem.
   * Sử dụng central navigation policy từ admin-navigation.ts.
   * Nếu Custom Role không có bất kỳ quyền xem nào -> trả về '/403' để tránh vòng lặp redirect vô tận.
   */
  function getHomeRoute(): string {
    if (isAdmin.value) {
      if (isSuperAdmin.value) return '/admin'
      return findFirstAuthorizedAdminRoute((p) => hasPermission(p), isSuperAdmin.value)
    }
    if (isOperator.value) return '/operator'
    return '/'
  }

  async function login(username: string, password: string): Promise<any> {
    const res = await authApi.login({ username, password })
    if (res?.data?.accessToken) {
      const payload = parseJwt(res.data.accessToken)
      if (!payload) {
        throw new Error('Mã xác thực từ máy chủ không hợp lệ hoặc đã hết hạn')
      }
      sessionEpoch++
      inflightRefreshPromise = null
      previewRole.value = null
      setHttpClientPreviewRole(null)
      liveProfile.value = null
      token.value = res.data.accessToken
      user.value = {
        username: res.data.username || payload?.sub || username,
        role: payload?.role || 'ROLE_CUSTOMER',
        customRole: res.data.customRole || payload?.customRole || payload?.role || 'ROLE_CUSTOMER',
        roleName: res.data.roleName || payload?.roleName || payload?.role || 'ROLE_CUSTOMER'
      }
      safeSetStorage('velobus_access_token', token.value)
      safeSetStorage('velobus_user', JSON.stringify(user.value))
      return res
    }
    throw new Error(res?.message || (res?.data as any)?.message || 'Không nhận được mã xác thực hợp lệ')
  }

  async function register(payload: any): Promise<any> {
    const res = await authApi.register(payload)
    if (res?.data?.accessToken) {
      const jwtData = parseJwt(res.data.accessToken)
      if (!jwtData) {
        throw new Error('Mã xác thực từ máy chủ không hợp lệ')
      }
      sessionEpoch++
      inflightRefreshPromise = null
      previewRole.value = null
      setHttpClientPreviewRole(null)
      liveProfile.value = null
      token.value = res.data.accessToken
      user.value = {
        username: res.data.username || jwtData?.sub || payload.username,
        role: jwtData?.role || 'ROLE_CUSTOMER',
        customRole: jwtData?.customRole || 'ROLE_CUSTOMER',
        roleName: jwtData?.roleName || 'Khách Hàng Đặt Vé'
      }
      safeSetStorage('velobus_access_token', token.value)
      safeSetStorage('velobus_user', JSON.stringify(user.value))
      return res
    }
    throw new Error(res?.message || (res?.data as any)?.message || 'Không nhận được mã xác thực hợp lệ')
  }

  function logout(): void {
    sessionEpoch++
    inflightRefreshPromise = null
    token.value = ''
    user.value = null
    previewRole.value = null
    liveProfile.value = null
    setHttpClientPreviewRole(null)
    safeRemoveStorage('velobus_access_token')
    safeRemoveStorage('velobus_user')
    safeRemoveStorage('velobus_preview_role')
  }

  // FE-SEC-004, FE-SEC-002 & FE-LOW-01: Lắng nghe sự kiện 401/403 và đồng bộ đăng xuất đa tab
  // luôn gỡ listener cũ trước khi gắn listener mới để đảm bảo tối đa 1 listener/event trên window.
  if (typeof window !== 'undefined' && typeof window.addEventListener === 'function') {
    if (activeUnauthorizedHandler) {
      window.removeEventListener('velobus:unauthorized', activeUnauthorizedHandler)
    }
    if (activeForbiddenHandler) {
      window.removeEventListener('velobus:forbidden', activeForbiddenHandler)
    }
    if (activeStorageHandler) {
      window.removeEventListener('storage', activeStorageHandler)
    }

    activeUnauthorizedHandler = () => {
      logout()
    }
    activeForbiddenHandler = () => {
      refreshProfile()
    }
    activeStorageHandler = (event: StorageEvent) => {
      if (event.key === 'velobus_access_token') {
        if (!event.newValue) {
          logout()
        } else if (event.newValue !== token.value) {
          sessionEpoch++
          inflightRefreshPromise = null
          token.value = event.newValue
          liveProfile.value = null
        }
      }
    }

    window.addEventListener('velobus:unauthorized', activeUnauthorizedHandler)
    window.addEventListener('velobus:forbidden', activeForbiddenHandler)
    window.addEventListener('storage', activeStorageHandler)
  }

  return {
    token,
    user,
    previewRole,
    liveProfile,
    permissionCatalog,
    isAuthenticated,
    jwtPayload,
    role,
    customRole,
    roleName,
    isAdmin,
    isSuperAdmin,
    isOperator,
    isCustomer,
    permissions,
    hasPermission,
    hasAnyPermission,
    startRolePreview,
    stopRolePreview,
    refreshProfile,
    syncPermissionCatalog,
    getHomeRoute,
    login,
    register,
    logout,
  }
})
