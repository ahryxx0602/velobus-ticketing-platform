/**
 * VeloBus API Envelope and Core Response Contracts
 * Strictly mirrors Spring Boot shared-kernel ApiResponse and PageResponse.
 */

export interface ApiResponse<T = unknown> {
  success: boolean
  message: string
  code?: string | null
  data?: T
  timestamp: string
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
  hasPrevious: boolean
}

export interface ApiErrorPayload {
  code?: string
  message: string
  timestamp?: string
  fieldErrors?: Record<string, string>
}

export interface BulkFailedItem {
  id: number
  reason: string
}

export interface BulkActionResult {
  totalRequested: number
  successCount: number
  failureCount: number
  succeededIds: number[]
  failedItems: BulkFailedItem[]
}

export type AuditScope = 'ADMIN' | 'OPERATOR' | 'CUSTOMER'

export interface AuditLogQueryParams {
  scope?: AuditScope
  outcome?: string
  action?: string
  keyword?: string
  from?: string
  to?: string
  page?: number
  size?: number
}

export interface AdminAuditLogDto {
  id: number
  createdAt: string
  actorUsername: string
  actorUserId: number | null
  actorRoles: string
  actorScope: AuditScope
  action: string
  resourceType: string
  resourceId: string | null
  outcome: 'SUCCESS' | 'FAILED' | string
  errorCode: string | null
  clientIp: string | null
  requestUri: string | null
  httpMethod: string | null
  summaryJson: string | null
  diffJson: string | null
  durationMs: number
}

export interface PersonalActivityLogDto {
  id: number
  createdAt: string
  actorUsername: string
  action: string
  resourceType: string
  resourceId: string | null
  outcome: 'SUCCESS' | 'FAILED' | string
  errorCode: string | null
  clientIp: string | null
  requestUri: string | null
  httpMethod: string | null
  summaryJson: string | null
  durationMs: number
}

export interface AuditRetentionConfigDto {
  retentionDays: number
  minDays: number
  maxDays: number
}
