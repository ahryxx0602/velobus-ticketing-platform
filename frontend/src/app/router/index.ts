import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/modules/auth/store'
import { resolveLegacyAdminRedirect } from '@/modules/admin/config/admin-navigation'
import CustomerLayout from '@/app/layouts/CustomerLayout.vue'

const routes = [
  {
    path: '/',
    component: CustomerLayout,
    children: [
      {
        path: '',
        name: 'customer-home',
        component: () => import('@/modules/catalog-booking/views/HomeView.vue'),
        meta: { requiresAuth: false, fullBleed: true },
      },
      {
        path: 'search',
        name: 'customer-trip-search',
        component: () => import('@/modules/catalog-booking/views/TripListView.vue'),
        meta: { requiresAuth: false },
      },
      {
        path: 'trips/:id/seats',
        name: 'trip-seat-selection',
        component: () => import('@/modules/catalog-booking/views/SeatSelectionView.vue'),
        meta: { requiresAuth: false },
      },
      {
        path: 'checkout/:bookingId?',
        name: 'customer-checkout',
        component: () => import('@/modules/catalog-booking/views/CheckoutView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_CUSTOMER'] },
      },
      {
        path: 'my-bookings',
        name: 'customer-my-bookings',
        component: () => import('@/modules/catalog-booking/views/MyBookingsView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_CUSTOMER'] },
      },
      {
        path: 'profile',
        name: 'customer-profile',
        component: () => import('@/modules/auth/views/UserProfileView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_CUSTOMER', 'ROLE_OPERATOR', 'ROLE_ADMIN'] },
      },
      {
        path: 'my-activity',
        name: 'customer-my-activity',
        component: () => import('@/modules/auth/views/CustomerActivityLogsView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_CUSTOMER', 'ROLE_OPERATOR', 'ROLE_ADMIN'] },
      },
    ],
  },
  {
    path: '/login',
    component: () => import('@/app/layouts/AuthLayout.vue'),
    children: [
      {
        path: '',
        name: 'auth-login',
        component: () => import('@/modules/auth/views/LoginView.vue'),
        meta: { requiresAuth: false },
      },
    ],
  },
  {
    path: '/register',
    component: () => import('@/app/layouts/AuthLayout.vue'),
    children: [
      {
        path: '',
        name: 'auth-register',
        component: () => import('@/modules/auth/views/RegisterView.vue'),
        meta: { requiresAuth: false },
      },
    ],
  },
  {
    path: '/operator',
    component: () => import('@/app/layouts/OperatorLayout.vue'),
    meta: { requiresAuth: true, roles: ['ROLE_OPERATOR'] },
    children: [
      {
        path: '',
        name: 'operator-dashboard',
        component: () => import('@/modules/partner/views/OperatorDashboardView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_OPERATOR'] },
      },
      {
        path: 'fleet',
        name: 'operator-fleet',
        component: () => import('@/modules/partner/views/FleetAndDriversView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_OPERATOR'] },
      },
      {
        path: 'trips',
        name: 'operator-trips',
        component: () => import('@/modules/partner/views/OperatorTripsView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_OPERATOR'] },
      },
      {
        path: 'banners',
        name: 'operator-banners',
        component: () => import('@/modules/partner/views/OperatorBannersView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_OPERATOR'] },
      },
      {
        path: 'profile',
        name: 'operator-profile',
        component: () => import('@/modules/partner/views/OperatorProfileView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_OPERATOR'] },
      },
      {
        path: 'activity-logs',
        name: 'operator-activity-logs',
        component: () => import('@/modules/partner/views/OperatorActivityLogsView.vue'),
        meta: { requiresAuth: true, roles: ['ROLE_OPERATOR'] },
      },
    ],
  },
  {
    path: '/admin',
    component: () => import('@/app/layouts/AdminLayout.vue'),
    meta: { requiresAuth: true, roles: ['ROLE_ADMIN'] },
    children: [
      {
        path: '',
        name: 'admin-dashboard',
        component: () => import('@/modules/admin/views/AdminDashboardView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['PAYMENT_REPORT_VIEW'],
        },
      },
      {
        path: 'bookings',
        name: 'admin-bookings',
        component: () => import('@/modules/admin/views/AdminBookingsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['BOOKING_VIEW'],
        },
      },
      {
        path: 'trips',
        name: 'admin-trips',
        component: () => import('@/modules/admin/views/AdminTripsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['TRIP_MANAGE_CRUD'],
        },
      },
      {
        path: 'stations',
        name: 'admin-stations',
        component: () => import('@/modules/admin/views/AdminStationsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['STATION_VIEW'],
        },
      },
      {
        path: 'operators',
        name: 'admin-operators',
        component: () => import('@/modules/admin/views/AdminOperatorsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['OPERATOR_VIEW'],
        },
      },
      {
        path: 'payments',
        name: 'admin-payments',
        component: () => import('@/modules/admin/views/AdminPaymentsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['PAYMENT_LIST_VIEW'],
        },
      },
      {
        path: 'withdrawals',
        name: 'admin-withdrawals',
        component: () => import('@/modules/admin/views/AdminWithdrawalsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['WITHDRAWAL_VIEW'],
        },
      },
      {
        path: 'banners',
        name: 'admin-banners',
        component: () => import('@/modules/admin/views/AdminBannersView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['BANNER_VIEW'],
        },
      },
      {
        path: 'users',
        name: 'admin-users',
        component: () => import('@/modules/admin/views/AdminUsersView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['USER_VIEW'],
        },
      },
      {
        path: 'roles',
        name: 'admin-roles',
        component: () => import('@/modules/admin/views/AdminRolesView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['ROLE_MANAGE_CRUD'],
        },
      },
      {
        path: 'settings',
        name: 'admin-settings',
        component: () => import('@/modules/admin/views/AdminSettingsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['SYSTEM_SETTINGS_MANAGE'],
        },
      },
      {
        path: 'audit-logs',
        name: 'admin-audit-logs',
        component: () => import('@/modules/admin/views/AdminAuditLogsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['AUDIT_LOG_VIEW'],
        },
      },
      // Legacy route compatibility
      {
        path: 'users-bookings',
        name: 'admin-users-bookings',
        component: () => import('@/modules/admin/views/AdminUsersBookingsView.vue'),
        meta: {
          requiresAuth: true,
          roles: ['ROLE_ADMIN'],
          requiredPermissions: ['USER_VIEW', 'ROLE_MANAGE_CRUD', 'BOOKING_VIEW'],
        },
      },
    ],
  },
  {
    path: '/403',
    name: 'forbidden',
    component: () => import('@/shared/views/ForbiddenView.vue'),
    meta: { requiresAuth: false },
  },
  {
    path: '/showcase',
    name: 'showcase-hub',
    component: () => import('@/showcase/ShowcaseHub.vue'),
    meta: { requiresAuth: false },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/shared/views/NotFoundView.vue'),
    meta: { requiresAuth: false },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

/**
 * Vue Router Navigation Guard - Cưỡng chế bảo mật RBAC & điều hướng động theo 26 API Permissions
 */
router.beforeEach((to, from) => {
  const auth = useAuthStore()

  // 1. Whitelist duy nhất route trạng thái 403 Forbidden (chống loop)
  if (to.name === 'forbidden') {
    return true
  }

  // 2. Chống lộ route nội bộ (Route Enumeration) cho khách vãng lai và vai trò trái phép
  const isInternalPath = /^\/(admin|operator)(\/|$)/i.test(to.path)
  if (isInternalPath) {
    if (!auth.isAuthenticated) {
      return {
        name: 'auth-login',
        query: { redirect: to.fullPath },
      }
    }
    const lowerPath = to.path.toLowerCase()
    const requiredRole = lowerPath.startsWith('/admin') ? 'ROLE_ADMIN' : 'ROLE_OPERATOR'
    if (auth.role !== requiredRole) {
      return {
        name: 'forbidden',
        replace: true,
      }
    }
  }

  // 3. Sau khi đã chốt chặn internal path, cho phép render not-found cho các route công khai không tồn tại
  if (to.name === 'not-found') {
    return true
  }

  // 4. Nếu đã đăng nhập mà truy cập lại trang Login -> Chuyển về trang chủ theo vai trò
  if (to.name === 'auth-login' && auth.isAuthenticated) {
    return auth.getHomeRoute()
  }

  // 5. Kiểm tra requiresAuth cho các route bảo vệ khác (khách hàng / profile)
  const requiresAuth = to.matched.some(record => record.meta?.requiresAuth)
  if (requiresAuth && !auth.isAuthenticated) {
    return {
      name: 'auth-login',
      query: { redirect: to.fullPath },
    }
  }

  // 6. Kiểm tra phân quyền vai trò (RBAC) cho route con cụ thể
  const requiredRolesRecord = [...to.matched].reverse().find(r => r.meta?.roles)
  const allowedRoles = requiredRolesRecord?.meta?.roles

  if (allowedRoles && Array.isArray(allowedRoles) && allowedRoles.length > 0) {
    if (auth.isAuthenticated && !allowedRoles.includes(auth.role)) {
      return {
        name: 'forbidden',
        replace: true,
      }
    }
  }

  // 6B. Điều hướng tương thích ngược (Legacy Route & Query Compatibility) cho Portal Admin
  if (auth.isAuthenticated && auth.isAdmin) {
    const legacyRedirect = resolveLegacyAdminRedirect(
      to.path,
      to.query,
      (p) => auth.hasPermission(p),
      auth.isSuperAdmin
    )
    if (legacyRedirect) {
      if (legacyRedirect === '/403') {
        return { name: 'forbidden', replace: true }
      }
      return legacyRedirect
    }
  }

  // 7. PHASE-07: Kiểm tra phân quyền Module/API động cho nhân sự hệ thống (Custom Admin Role)
  const requiredPermsRecord = [...to.matched].reverse().find(r => r.meta?.requiredPermissions)
  const requiredPermissions = requiredPermsRecord?.meta?.requiredPermissions

  if (requiredPermissions && Array.isArray(requiredPermissions) && requiredPermissions.length > 0) {
    if (auth.isAuthenticated && auth.isAdmin && !auth.hasAnyPermission(requiredPermissions)) {
      return {
        name: 'forbidden',
        replace: true,
      }
    }
  }

  return true
})

export default router
