/**
 * VeloBus Admin Governance Types
 * Strictly synchronized with Backend DTOs:
 * - UserDetailResponse.java
 * - SystemRoleResponse.java
 * - PaymentDetailResponse.java
 * - PaymentReportResponse.java
 * - AdminPartnerController (/api/v1/admin/settings)
 */
import type { AdminPermissionCode, UserBaseRole } from './rbac'
import type { PaymentMethod } from './booking'

export type AdminUserCategory = 'CUSTOMER' | 'OPERATOR' | 'SYSTEM'

export type AdminUserStatus = 'ACTIVE' | 'LOCKED' | 'PENDING_VERIFY'

export type PaymentStatus = 'PENDING' | 'SUCCESS' | 'FAILED' | 'REFUNDED'

export interface AdminUserDto {
  id: number
  username: string
  email?: string | null
  fullName?: string | null
  phone?: string | null
  role: UserBaseRole | string
  customRole?: string | null
  roleName?: string | null
  category?: AdminUserCategory | string | null
  status: AdminUserStatus
  createdAt?: string
  updatedAt?: string
}

export interface SystemRoleDto {
  id: number
  code: string
  name: string
  description?: string | null
  category?: string | null
  permissions: (AdminPermissionCode | string)[]
  systemDefault: boolean
  userCount: number
  createdAt?: string
  updatedAt?: string
}

/**
 * Mirrors GET /api/v1/admin/settings (Map<String, String>) and structured setting keys.
 */
export interface SystemSettingsDto {
  global_commission_rate?: string
  platform_logo_url?: string
  min_withdrawal_amount?: string
  platformName?: string
  defaultCommissionRate?: number | string
  seatHoldTtlMinutes?: number | string
  turnaroundBufferMinutes?: number | string
  escrowSettlementDelayHours?: number | string
  updatedAt?: string
  [key: string]: string | number | boolean | undefined
}

export interface PaymentDetailDto {
  id: number
  paymentReference: string
  bookingId: number
  amount: number
  currency: string
  paymentMethod: PaymentMethod | string
  transactionId?: string | null
  status: PaymentStatus
  paymentTime?: string | null
  refundAmount?: number | null
  refundReason?: string | null
  refundedAt?: string | null
  reconciliationRequired: boolean
  createdAt?: string
}

export interface PaymentReportDto {
  grossRevenue: number
  totalRefunded: number
  netRevenue: number
  totalTransactions: number
  successCount: number
  failedCount: number
  refundedCount: number
  pendingCount: number
  reconciliationCount: number
  revenueByMethod: Record<string, number>
  reconciliationTransactions: PaymentDetailDto[]
}
