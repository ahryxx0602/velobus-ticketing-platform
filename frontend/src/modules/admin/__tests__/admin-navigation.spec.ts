import { describe, it, expect } from 'vitest'
import {
  ADMIN_NAV_GROUPS,
  ALL_ADMIN_DESTINATIONS,
  ADMIN_FOOTER_ACTION,
  getAuthorizedAdminNavGroups,
  findFirstAuthorizedAdminRoute,
  resolveLegacyAdminRedirect,
  getAdminRouteTitle
} from '../config/admin-navigation'
import type { AdminPermissionCode } from '@/types/rbac'

describe('Admin Navigation Policy & Enterprise IA Suite (NAV-01 through NAV-10)', () => {
  describe('NAV-01: Information Architecture - 5 Groups x 11 Destinations', () => {
    it('defines exactly 5 navigation groups in the specified order', () => {
      expect(ADMIN_NAV_GROUPS).toHaveLength(5)
      expect(ADMIN_NAV_GROUPS.map(g => g.title)).toEqual([
        'TỔNG QUAN',
        'VẬN HÀNH',
        'TÀI CHÍNH',
        'TRUYỀN THÔNG',
        'HỆ THỐNG'
      ])
    })

    it('defines exactly 12 destinations across the 5 groups', () => {
      expect(ALL_ADMIN_DESTINATIONS).toHaveLength(12)
      const expectedPaths = [
        '/admin',
        '/admin/bookings',
        '/admin/trips',
        '/admin/stations',
        '/admin/operators',
        '/admin/payments',
        '/admin/withdrawals',
        '/admin/banners',
        '/admin/users',
        '/admin/roles',
        '/admin/settings',
        '/admin/audit-logs'
      ]
      expect(ALL_ADMIN_DESTINATIONS.map(d => d.to)).toEqual(expectedPaths)
    })

    it('each destination has valid routeName, label, icon, and requiredPermission', () => {
      ALL_ADMIN_DESTINATIONS.forEach(dest => {
        expect(dest.id).toBeTruthy()
        expect(dest.label).toBeTruthy()
        expect(dest.routeName).toBeTruthy()
        expect(dest.to).toBeTruthy()
        expect(dest.icon).toBeDefined()
        expect(dest.requiredPermission).toBeTruthy()
      })
    })

    it('configures external link in footer to public booking home', () => {
      expect(ADMIN_FOOTER_ACTION.label).toBe('Trang chủ đặt vé')
      expect(ADMIN_FOOTER_ACTION.to).toBe('/')
      expect(ADMIN_FOOTER_ACTION.external).toBe(true)
      expect(ADMIN_FOOTER_ACTION.icon).toBeDefined()
    })
  })

  describe('NAV-02 & NAV-03: Super Admin Access', () => {
    it('grants Super Admin full visibility across all 5 groups and 11 items', () => {
      const authorizedGroups = getAuthorizedAdminNavGroups(() => false, true)
      expect(authorizedGroups).toHaveLength(5)
      const allItems = authorizedGroups.flatMap(g => g.items)
      expect(allItems).toHaveLength(12)
    })

    it('findFirstAuthorizedAdminRoute returns /admin for Super Admin', () => {
      const route = findFirstAuthorizedAdminRoute(() => false, true)
      expect(route).toBe('/admin')
    })
  })

  describe('NAV-04: Role-Based Navigation Filtering', () => {
    it('filters out groups with zero authorized destinations', () => {
      // Role with only BANNER_VIEW (TRUYỀN THÔNG)
      const hasPerm = (code: AdminPermissionCode) => code === 'BANNER_VIEW'
      const groups = getAuthorizedAdminNavGroups(hasPerm, false)

      expect(groups).toHaveLength(1)
      expect(groups[0].title).toBe('TRUYỀN THÔNG')
      expect(groups[0].items).toHaveLength(1)
      expect(groups[0].items[0].to).toBe('/admin/banners')
    })

    it('shows only authorized destinations within a group', () => {
      // Role with STATION_VIEW only in VẬN HÀNH
      const hasPerm = (code: AdminPermissionCode) => code === 'STATION_VIEW'
      const groups = getAuthorizedAdminNavGroups(hasPerm, false)

      expect(groups).toHaveLength(1)
      expect(groups[0].title).toBe('VẬN HÀNH')
      expect(groups[0].items).toHaveLength(1)
      expect(groups[0].items[0].to).toBe('/admin/stations')
    })
  })

  describe('NAV-05 & NAV-06: First Authorized Route Resolution', () => {
    it('findFirstAuthorizedAdminRoute returns /admin when user has PAYMENT_REPORT_VIEW', () => {
      const hasPerm = (code: AdminPermissionCode) => code === 'PAYMENT_REPORT_VIEW'
      expect(findFirstAuthorizedAdminRoute(hasPerm, false)).toBe('/admin')
    })

    it('findFirstAuthorizedAdminRoute returns the first authorized destination in order', () => {
      const hasPerm = (code: AdminPermissionCode) => code === 'WITHDRAWAL_VIEW'
      expect(findFirstAuthorizedAdminRoute(hasPerm, false)).toBe('/admin/withdrawals')
    })
  })

  describe('NAV-07: Fail-Closed Protection on Empty Permissions', () => {
    it('findFirstAuthorizedAdminRoute returns /403 when user has empty permissions', () => {
      expect(findFirstAuthorizedAdminRoute(() => false, false)).toBe('/403')
    })

    it('getAuthorizedAdminNavGroups returns empty array when user has empty permissions', () => {
      expect(getAuthorizedAdminNavGroups(() => false, false)).toEqual([])
    })
  })

  describe('NAV-08: Legacy /admin/users-bookings Compatibility', () => {
    it('respects deep-link tab parameter when user has permission', () => {
      const hasPerm = (code: AdminPermissionCode) => ['USER_VIEW', 'ROLE_MANAGE_CRUD', 'BOOKING_VIEW'].includes(code)

      expect(resolveLegacyAdminRedirect('/admin/users-bookings', { tab: 'users' }, hasPerm)).toBe('/admin/users')
      expect(resolveLegacyAdminRedirect('/admin/users-bookings', { tab: 'roles' }, hasPerm)).toBe('/admin/roles')
      expect(resolveLegacyAdminRedirect('/admin/users-bookings', { tab: 'bookings' }, hasPerm)).toBe('/admin/bookings')
    })

    it('falls back in order (users -> roles -> bookings) when tab is omitted', () => {
      // Has only BOOKING_VIEW
      const bookingOnly = (code: AdminPermissionCode) => code === 'BOOKING_VIEW'
      expect(resolveLegacyAdminRedirect('/admin/users-bookings', {}, bookingOnly)).toBe('/admin/bookings')

      // Has only ROLE_MANAGE_CRUD
      const roleOnly = (code: AdminPermissionCode) => code === 'ROLE_MANAGE_CRUD'
      expect(resolveLegacyAdminRedirect('/admin/users-bookings', {}, roleOnly)).toBe('/admin/roles')

      // Has USER_VIEW
      const userOnly = (code: AdminPermissionCode) => code === 'USER_VIEW'
      expect(resolveLegacyAdminRedirect('/admin/users-bookings', {}, userOnly)).toBe('/admin/users')
    })

    it('returns /403 if user lacks all 3 permissions', () => {
      expect(resolveLegacyAdminRedirect('/admin/users-bookings', {}, () => false)).toBe('/403')
    })
  })

  describe('NAV-09: Legacy /admin/settings Compatibility', () => {
    it('redirects to /admin/stations or /admin/trips when tab parameter is present', () => {
      const hasAll = (code: AdminPermissionCode) => ['STATION_VIEW', 'TRIP_MANAGE_CRUD', 'SYSTEM_SETTINGS_MANAGE'].includes(code)

      expect(resolveLegacyAdminRedirect('/admin/settings', { tab: 'stations' }, hasAll)).toBe('/admin/stations')
      expect(resolveLegacyAdminRedirect('/admin/settings', { tab: 'trips' }, hasAll)).toBe('/admin/trips')
      expect(resolveLegacyAdminRedirect('/admin/settings', { section: 'stations' }, hasAll)).toBe('/admin/stations')
    })

    it('redirects station-only or trip-only users accessing /admin/settings to their authorized view', () => {
      const stationOnly = (code: AdminPermissionCode) => code === 'STATION_VIEW'
      expect(resolveLegacyAdminRedirect('/admin/settings', {}, stationOnly)).toBe('/admin/stations')

      const tripOnly = (code: AdminPermissionCode) => code === 'TRIP_MANAGE_CRUD'
      expect(resolveLegacyAdminRedirect('/admin/settings', {}, tripOnly)).toBe('/admin/trips')
    })

    it('allows users with SYSTEM_SETTINGS_MANAGE to access /admin/settings directly', () => {
      const settingsOnly = (code: AdminPermissionCode) => code === 'SYSTEM_SETTINGS_MANAGE'
      expect(resolveLegacyAdminRedirect('/admin/settings', {}, settingsOnly)).toBeNull()
    })
  })

  describe('NAV-10: /admin Dashboard Fallback & Title Resolver', () => {
    it('redirects non-report users to /admin/payments if they have PAYMENT_LIST_VIEW', () => {
      const paymentOnly = (code: AdminPermissionCode) => code === 'PAYMENT_LIST_VIEW'
      expect(resolveLegacyAdminRedirect('/admin', {}, paymentOnly)).toBe('/admin/payments')
    })

    it('redirects non-report users to first authorized route if they lack PAYMENT_LIST_VIEW', () => {
      const bannerOnly = (code: AdminPermissionCode) => code === 'BANNER_VIEW'
      expect(resolveLegacyAdminRedirect('/admin', {}, bannerOnly)).toBe('/admin/banners')
    })

    it('getAdminRouteTitle resolves Vietnamese titles for each route', () => {
      expect(getAdminRouteTitle('admin-dashboard')).toBe('Tổng quan')
      expect(getAdminRouteTitle('admin-bookings')).toBe('Đơn đặt vé')
      expect(getAdminRouteTitle('admin-trips')).toBe('Chuyến xe')
      expect(getAdminRouteTitle('admin-stations')).toBe('Bến xe')
      expect(getAdminRouteTitle('admin-operators')).toBe('Nhà xe')
      expect(getAdminRouteTitle('admin-payments')).toBe('Đối soát thanh toán')
      expect(getAdminRouteTitle('admin-withdrawals')).toBe('Yêu cầu rút tiền')
      expect(getAdminRouteTitle('admin-banners')).toBe('Banner')
      expect(getAdminRouteTitle('admin-users')).toBe('Người dùng')
      expect(getAdminRouteTitle('admin-roles')).toBe('Vai trò & Phân quyền')
      expect(getAdminRouteTitle('admin-settings')).toBe('Cấu hình hệ thống')
      expect(getAdminRouteTitle('unknown-route')).toBe('Quản trị hệ thống')
    })
  })
})
