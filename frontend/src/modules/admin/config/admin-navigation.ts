import type { Component } from 'vue'
import {
  LayoutDashboard,
  Ticket,
  Route,
  MapPin,
  Bus,
  ReceiptText,
  Wallet,
  Image,
  Users,
  ShieldCheck,
  Settings,
  History,
  ExternalLink
} from 'lucide-vue-next'
import type { AdminPermissionCode } from '@/types/rbac'

export type AdminDestinationId =
  | 'admin-dashboard'
  | 'admin-bookings'
  | 'admin-trips'
  | 'admin-stations'
  | 'admin-operators'
  | 'admin-payments'
  | 'admin-withdrawals'
  | 'admin-banners'
  | 'admin-users'
  | 'admin-roles'
  | 'admin-settings'
  | 'admin-audit-logs'

export interface AdminNavItem {
  id: AdminDestinationId
  label: string
  to: string
  routeName: string
  exact: boolean
  icon: Component
  requiredPermission: AdminPermissionCode
  description?: string
}

export interface AdminNavGroup {
  id: string
  title: string
  items: AdminNavItem[]
}

export interface AdminFooterAction {
  label: string
  to: string
  icon: Component
  external: boolean
}

/**
 * 5 Navigation Groups x 11 Business Destinations
 * Strictly adheres to VeloBus Target Information Architecture (Section 4 & 5)
 */
export const ADMIN_NAV_GROUPS: readonly AdminNavGroup[] = [
  {
    id: 'overview',
    title: 'TỔNG QUAN',
    items: [
      {
        id: 'admin-dashboard',
        label: 'Tổng quan',
        to: '/admin',
        routeName: 'admin-dashboard',
        exact: true,
        icon: LayoutDashboard,
        requiredPermission: 'PAYMENT_REPORT_VIEW',
        description: 'Báo cáo KPI doanh thu và tổng quan tài chính sàn'
      }
    ]
  },
  {
    id: 'operations',
    title: 'VẬN HÀNH',
    items: [
      {
        id: 'admin-bookings',
        label: 'Đơn đặt vé',
        to: '/admin/bookings',
        routeName: 'admin-bookings',
        exact: false,
        icon: Ticket,
        requiredPermission: 'BOOKING_VIEW',
        description: 'Quản lý toàn bộ đơn đặt vé và xử lý hoàn tiền cưỡng chế'
      },
      {
        id: 'admin-trips',
        label: 'Chuyến xe',
        to: '/admin/trips',
        routeName: 'admin-trips',
        exact: false,
        icon: Route,
        requiredPermission: 'TRIP_MANAGE_CRUD',
        description: 'Lịch trình, điều phối và kiểm soát chuyến xe toàn mạng lưới'
      },
      {
        id: 'admin-stations',
        label: 'Bến xe',
        to: '/admin/stations',
        routeName: 'admin-stations',
        exact: false,
        icon: MapPin,
        requiredPermission: 'STATION_VIEW',
        description: 'Danh mục bến xe liên tỉnh, điểm đón trả khách'
      },
      {
        id: 'admin-operators',
        label: 'Nhà xe',
        to: '/admin/operators',
        routeName: 'admin-operators',
        exact: false,
        icon: Bus,
        requiredPermission: 'OPERATOR_VIEW',
        description: 'Thẩm định hồ sơ nhà xe, đình chỉ và chiết khấu hoa hồng'
      }
    ]
  },
  {
    id: 'finance',
    title: 'TÀI CHÍNH',
    items: [
      {
        id: 'admin-payments',
        label: 'Đối soát thanh toán',
        to: '/admin/payments',
        routeName: 'admin-payments',
        exact: false,
        icon: ReceiptText,
        requiredPermission: 'PAYMENT_LIST_VIEW',
        description: 'Lịch sử giao dịch thanh toán và đối soát số dư VNPay ↔ Escrow'
      },
      {
        id: 'admin-withdrawals',
        label: 'Yêu cầu rút tiền',
        to: '/admin/withdrawals',
        routeName: 'admin-withdrawals',
        exact: false,
        icon: Wallet,
        requiredPermission: 'WITHDRAWAL_VIEW',
        description: 'Thẩm định và giải ngân tiền ví ký quỹ cho nhà xe'
      }
    ]
  },
  {
    id: 'media',
    title: 'TRUYỀN THÔNG',
    items: [
      {
        id: 'admin-banners',
        label: 'Banner',
        to: '/admin/banners',
        routeName: 'admin-banners',
        exact: false,
        icon: Image,
        requiredPermission: 'BANNER_VIEW',
        description: 'Quản lý chiến dịch quảng cáo và kiểm duyệt banner'
      }
    ]
  },
  {
    id: 'system',
    title: 'HỆ THỐNG',
    items: [
      {
        id: 'admin-users',
        label: 'Người dùng',
        to: '/admin/users',
        routeName: 'admin-users',
        exact: false,
        icon: Users,
        requiredPermission: 'USER_VIEW',
        description: 'Tài khoản khách hàng, chủ xe và nhân sự quản trị'
      },
      {
        id: 'admin-roles',
        label: 'Vai trò & Phân quyền',
        to: '/admin/roles',
        routeName: 'admin-roles',
        exact: false,
        icon: ShieldCheck,
        requiredPermission: 'ROLE_MANAGE_CRUD',
        description: 'Quản trị ma trận 26 quyền API và Custom Role hệ thống'
      },
      {
        id: 'admin-settings',
        label: 'Cấu hình hệ thống',
        to: '/admin/settings',
        routeName: 'admin-settings',
        exact: false,
        icon: Settings,
        requiredPermission: 'SYSTEM_SETTINGS_MANAGE',
        description: 'Cấu hình hoa hồng mặc định sàn, TTL Redis và tham số vận hành'
      },
      {
        id: 'admin-audit-logs',
        label: 'Nhật ký hoạt động',
        to: '/admin/audit-logs',
        routeName: 'admin-audit-logs',
        exact: false,
        icon: History,
        requiredPermission: 'AUDIT_LOG_VIEW',
        description: 'Theo dõi nhật ký thao tác Khách hàng, Nhà xe và Quản trị viên'
      }
    ]
  }
]

export const ADMIN_FOOTER_ACTION: AdminFooterAction = {
  label: 'Trang chủ đặt vé',
  to: '/',
  icon: ExternalLink,
  external: true
}

/**
 * Danh sách phẳng tất cả 11 destinations theo thứ tự ưu tiên hệ thống
 */
export const ALL_ADMIN_DESTINATIONS: readonly AdminNavItem[] = ADMIN_NAV_GROUPS.flatMap(g => g.items)

/**
 * Lấy danh sách nhóm điều hướng admin đã được lọc theo quyền của người dùng hiện tại
 */
export function getAuthorizedAdminNavGroups(
  hasPermissionFn: (code: AdminPermissionCode) => boolean,
  isSuperAdmin: boolean = false
): AdminNavGroup[] {
  return ADMIN_NAV_GROUPS.map(group => {
    const authorizedItems = isSuperAdmin
      ? [...group.items]
      : group.items.filter(item => hasPermissionFn(item.requiredPermission))
    return {
      ...group,
      items: authorizedItems
    }
  }).filter(group => group.items.length > 0)
}

/**
 * Tìm route đầu tiên mà nhân viên Admin có quyền truy cập.
 * - Super Admin luôn truy cập /admin
 * - Custom Role: duyệt qua 11 điểm đến theo thứ tự ưu tiên
 * - Nếu không có quyền nào -> trả về '/403'
 */
export function findFirstAuthorizedAdminRoute(
  hasPermissionFn: (code: AdminPermissionCode) => boolean,
  isSuperAdmin: boolean = false
): string {
  if (isSuperAdmin) return '/admin'
  for (const item of ALL_ADMIN_DESTINATIONS) {
    if (hasPermissionFn(item.requiredPermission)) {
      return item.to
    }
  }
  return '/403'
}

/**
 * Giải quyết điều hướng tương thích ngược (Legacy Compatibility Resolvers)
 */
export function resolveLegacyAdminRedirect(
  path: string,
  query: Record<string, any>,
  hasPermissionFn: (code: AdminPermissionCode) => boolean,
  isSuperAdmin: boolean = false
): string | null {
  const normalizedPath = path.replace(/\/+$/, '')

  // 1. Legacy `/admin/users-bookings`
  if (normalizedPath === '/admin/users-bookings') {
    const tab = String(query.tab || '').toLowerCase()
    if (tab === 'users' && (isSuperAdmin || hasPermissionFn('USER_VIEW'))) {
      return '/admin/users'
    }
    if (tab === 'roles' && (isSuperAdmin || hasPermissionFn('ROLE_MANAGE_CRUD'))) {
      return '/admin/roles'
    }
    if (tab === 'bookings' && (isSuperAdmin || hasPermissionFn('BOOKING_VIEW'))) {
      return '/admin/bookings'
    }

    // Nếu người dùng có đủ cả 3 quyền (hoặc Super Admin) và không chỉ định tab, cho phép truy cập màn hình gộp cũ AdminUsersBookingsView
    if ((isSuperAdmin || (hasPermissionFn('USER_VIEW') && hasPermissionFn('ROLE_MANAGE_CRUD') && hasPermissionFn('BOOKING_VIEW'))) && !query.tab) {
      return null
    }

    // Thứ tự ưu tiên cũ cho người dùng có một phần quyền: users -> roles -> bookings
    if (isSuperAdmin || hasPermissionFn('USER_VIEW')) return '/admin/users'
    if (hasPermissionFn('ROLE_MANAGE_CRUD')) return '/admin/roles'
    if (hasPermissionFn('BOOKING_VIEW')) return '/admin/bookings'
    return '/403'
  }

  // 2. Legacy `/admin/settings` khi truy cập tab bến xe/chuyến xe hoặc user không có quyền SYSTEM_SETTINGS_MANAGE
  if (normalizedPath === '/admin/settings') {
    const tabOrSection = String(query.tab || query.section || '').toLowerCase()
    if ((tabOrSection === 'stations' || tabOrSection === 'station') && (isSuperAdmin || hasPermissionFn('STATION_VIEW'))) {
      return '/admin/stations'
    }
    if ((tabOrSection === 'trips' || tabOrSection === 'trip') && (isSuperAdmin || hasPermissionFn('TRIP_MANAGE_CRUD'))) {
      return '/admin/trips'
    }

    // Nếu không có quyền SYSTEM_SETTINGS_MANAGE nhưng có quyền bến xe hoặc chuyến xe
    if (!isSuperAdmin && !hasPermissionFn('SYSTEM_SETTINGS_MANAGE')) {
      if (hasPermissionFn('STATION_VIEW')) return '/admin/stations'
      if (hasPermissionFn('TRIP_MANAGE_CRUD')) return '/admin/trips'
      return '/403'
    }
  }

  // 3. `/admin` khi user không có quyền PAYMENT_REPORT_VIEW
  if (normalizedPath === '/admin') {
    if (!isSuperAdmin && !hasPermissionFn('PAYMENT_REPORT_VIEW')) {
      if (hasPermissionFn('PAYMENT_LIST_VIEW')) return '/admin/payments'
      return findFirstAuthorizedAdminRoute(hasPermissionFn, isSuperAdmin)
    }
  }

  return null
}

/**
 * Trả về tiêu đề tiếng Việt theo tên route
 */
export function getAdminRouteTitle(routeName?: string | null): string {
  if (!routeName) return 'Quản trị hệ thống'
  const found = ALL_ADMIN_DESTINATIONS.find(d => d.routeName === routeName)
  return found ? found.label : 'Quản trị hệ thống'
}
