import httpClient from '@/shared/api/httpClient'
import type {
  AdminAuditLogDto,
  ApiResponse,
  AuditLogQueryParams,
  AuditRetentionConfigDto,
  BulkActionResult,
  PageResponse,
} from '@/types/api'
import type {
  AdminUserDto,
  PaymentDetailDto,
  PaymentReportDto,
  SystemRoleDto,
  SystemSettingsDto,
} from '@/types/admin'
import type { BannerDto, OperatorDto, WithdrawalRequestDto } from '@/types/partner'

export const adminApi = {
  // 1. Operators Governance & Commission
  getOperators(status?: string) {
    return httpClient.get<ApiResponse<OperatorDto[]>>('/admin/partners/operators', {
      params: status ? { status } : {},
    })
  },
  createOperator(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<OperatorDto>>('/admin/partners/operators', payload)
  },
  updateOperator(id: number | string, payload: Record<string, any>) {
    return httpClient.put<ApiResponse<OperatorDto>>(`/admin/partners/operators/${id}`, payload)
  },
  deleteOperator(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/partners/operators/${id}`)
  },
  approveOperator(id: number | string) {
    return httpClient.put<ApiResponse<OperatorDto>>(`/admin/partners/operators/${id}/approve`)
  },
  rejectOperator(id: number | string, note?: string) {
    return httpClient.put<ApiResponse<OperatorDto>>(`/admin/partners/operators/${id}/reject`, { note })
  },
  suspendOperator(id: number | string, note?: string) {
    return httpClient.put<ApiResponse<OperatorDto>>(`/admin/partners/operators/${id}/suspend`, { note })
  },
  updateOperatorCommission(id: number | string, commissionRate: number | string) {
    return httpClient.put<ApiResponse<OperatorDto>>(`/admin/partners/operators/${id}/commission`, { commissionRate })
  },
  getTrashedOperators() {
    return httpClient.get<ApiResponse<OperatorDto[]>>('/admin/partners/operators/trash')
  },
  restoreOperator(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/admin/partners/operators/${id}/restore`)
  },
  hardDeleteOperator(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/partners/operators/${id}/hard`)
  },
  bulkApproveOperators(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/operators/bulk-approve', { ids })
  },
  bulkRejectOperators(ids: number[], note?: string) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/operators/bulk-reject', { ids, note })
  },
  bulkSuspendOperators(ids: number[], note?: string) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/operators/bulk-suspend', { ids, note })
  },
  bulkCommissionOperators(ids: number[], commissionRate: number | string) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/operators/bulk-commission', {
      ids,
      commissionRate,
    })
  },
  bulkSoftDeleteOperators(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/operators/bulk-soft-delete', { ids })
  },
  bulkRestoreOperators(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/operators/bulk-restore', { ids })
  },
  bulkHardDeleteOperators(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/operators/bulk-hard-delete', { ids })
  },
  updateGlobalCommission(commissionRate: number | string) {
    return httpClient.put<ApiResponse<string>>('/admin/partners/commission/global', { commissionRate })
  },
  getGlobalCommission() {
    return httpClient.get<ApiResponse<{ commissionRate: number }>>('/admin/partners/commission/global')
  },

  // 2. Withdrawals
  getWithdrawals(status?: string) {
    return httpClient.get<ApiResponse<WithdrawalRequestDto[]>>('/admin/partners/withdrawals', {
      params: status ? { status } : {},
    })
  },
  approveWithdrawal(id: number | string, note?: string) {
    return httpClient.put<ApiResponse<WithdrawalRequestDto>>(`/admin/partners/withdrawals/${id}/approve`, { note })
  },
  rejectWithdrawal(id: number | string, note?: string) {
    return httpClient.put<ApiResponse<WithdrawalRequestDto>>(`/admin/partners/withdrawals/${id}/reject`, { note })
  },

  // 3. Banners
  getBanners(status?: string) {
    return httpClient.get<ApiResponse<BannerDto[]>>('/admin/partners/banners', {
      params: status ? { status } : {},
    })
  },
  approveBanner(id: number | string) {
    return httpClient.put<ApiResponse<BannerDto>>(`/admin/partners/banners/${id}/approve`)
  },
  rejectBanner(id: number | string, note?: string) {
    return httpClient.put<ApiResponse<BannerDto>>(`/admin/partners/banners/${id}/reject`, { note })
  },
  createPlatformBanner(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<BannerDto>>('/admin/partners/banners/platform', payload)
  },
  updateBanner(id: number | string, payload: Record<string, any>) {
    return httpClient.put<ApiResponse<BannerDto>>(`/admin/partners/banners/${id}`, payload)
  },
  deleteBanner(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/partners/banners/${id}`)
  },
  getTrashedBanners() {
    return httpClient.get<ApiResponse<BannerDto[]>>('/admin/partners/banners/trash')
  },
  restoreBanner(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/admin/partners/banners/${id}/restore`)
  },
  hardDeleteBanner(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/partners/banners/${id}/hard`)
  },
  bulkApproveBanners(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/banners/bulk-approve', { ids })
  },
  bulkRejectBanners(ids: number[], note?: string) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/banners/bulk-reject', { ids, note })
  },
  bulkSoftDeleteBanners(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/banners/bulk-soft-delete', { ids })
  },
  bulkRestoreBanners(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/banners/bulk-restore', { ids })
  },
  bulkHardDeleteBanners(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/partners/banners/bulk-hard-delete', { ids })
  },

  // 4. Financial & Payments Reports
  getPaymentReport(startDate?: string, endDate?: string) {
    return httpClient.get<ApiResponse<PaymentReportDto>>('/admin/payments/reports', { params: { startDate, endDate } })
  },
  getPayments(params?: Record<string, any>) {
    return httpClient.get<ApiResponse<PageResponse<PaymentDetailDto>>>('/admin/payments', { params })
  },
  reconcilePayment(id: number | string, note?: string) {
    return httpClient.post<ApiResponse<PaymentDetailDto>>(`/admin/payments/${id}/reconcile`, { note })
  },

  // 5. User Management (3 Categories: Customer, Operator, System Staff)
  getUsers(params?: Record<string, any>) {
    return httpClient.get<ApiResponse<PageResponse<AdminUserDto>>>('/admin/users', { params })
  },
  getUserDetail(id: number | string) {
    return httpClient.get<ApiResponse<AdminUserDto>>(`/admin/users/${id}`)
  },
  createUser(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<AdminUserDto>>('/admin/users', payload)
  },
  updateUser(id: number | string, payload: Record<string, any>) {
    return httpClient.put<ApiResponse<AdminUserDto>>(`/admin/users/${id}`, payload)
  },
  deleteUser(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/users/${id}`)
  },
  updateUserStatus(id: number | string, status: string) {
    return httpClient.patch<ApiResponse<AdminUserDto>>(`/admin/users/${id}/status`, { status })
  },
  changeUserRole(id: number | string, role: string) {
    return httpClient.patch<ApiResponse<AdminUserDto>>(`/admin/users/${id}/role`, { role })
  },
  resetUserPassword(id: number | string, newPassword: string) {
    return httpClient.post<ApiResponse<void>>(`/admin/users/${id}/reset-password`, { newPassword })
  },
  getTrashedUsers() {
    return httpClient.get<ApiResponse<AdminUserDto[]>>('/admin/users/trash')
  },
  restoreUser(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/admin/users/${id}/restore`)
  },
  hardDeleteUser(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/users/${id}/hard`)
  },
  bulkUpdateUserStatus(ids: number[], status: string) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/users/bulk-status', { ids, status })
  },
  bulkChangeUserRole(ids: number[], role: string) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/users/bulk-role', { ids, role })
  },
  bulkSoftDeleteUsers(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/users/bulk-soft-delete', { ids })
  },
  bulkRestoreUsers(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/users/bulk-restore', { ids })
  },
  bulkHardDeleteUsers(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/users/bulk-hard-delete', { ids })
  },

  // 6. Dynamic System Roles & 7x26 API Permissions Matrix
  getPermissionsCatalog() {
    return httpClient.get('/admin/roles/permissions-catalog')
  },
  getRoles() {
    return httpClient.get<ApiResponse<SystemRoleDto[]>>('/admin/roles')
  },
  createRole(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<SystemRoleDto>>('/admin/roles', payload)
  },
  updateRole(id: number | string, payload: Record<string, any>) {
    return httpClient.put<ApiResponse<SystemRoleDto>>(`/admin/roles/${id}`, payload)
  },
  deleteRole(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/roles/${id}`)
  },
  getTrashedRoles() {
    return httpClient.get<ApiResponse<SystemRoleDto[]>>('/admin/roles/trash')
  },
  restoreRole(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/admin/roles/${id}/restore`)
  },
  hardDeleteRole(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/roles/${id}/hard`)
  },
  bulkSoftDeleteRoles(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/roles/bulk-soft-delete', { ids })
  },
  bulkRestoreRoles(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/roles/bulk-restore', { ids })
  },
  bulkHardDeleteRoles(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/roles/bulk-hard-delete', { ids })
  },

  // 7. Bookings & Admin Refund
  getBookings(params?: Record<string, any>) {
    return httpClient.get('/admin/bookings', { params })
  },
  refundBooking(bookingReference: string, payload: Record<string, any>) {
    return httpClient.post(`/admin/bookings/${bookingReference}/refund`, payload)
  },

  // 8. Stations, Trips & Global Settings Management
  getStations() {
    return httpClient.get('/admin/stations')
  },
  createStation(payload: Record<string, any>) {
    return httpClient.post('/admin/stations', payload)
  },
  updateStation(id: number | string, payload: Record<string, any>) {
    return httpClient.put(`/admin/stations/${id}`, payload)
  },
  deleteStation(id: number | string) {
    return httpClient.delete(`/admin/stations/${id}`)
  },
  getTrashedStations() {
    return httpClient.get<ApiResponse<any[]>>('/admin/stations/trash')
  },
  restoreStation(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/admin/stations/${id}/restore`)
  },
  hardDeleteStation(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/stations/${id}/hard`)
  },
  bulkCreateStations(items: Record<string, any>[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/stations/bulk', items)
  },
  bulkSoftDeleteStations(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/stations/bulk-soft-delete', { ids })
  },
  bulkRestoreStations(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/stations/bulk-restore', { ids })
  },
  bulkHardDeleteStations(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/stations/bulk-hard-delete', { ids })
  },
  getTrips() {
    return httpClient.get('/admin/trips')
  },
  createTrip(payload: Record<string, any>) {
    return httpClient.post('/admin/trips', payload)
  },
  updateTrip(id: number | string, payload: Record<string, any>) {
    return httpClient.put(`/admin/trips/${id}`, payload)
  },
  cancelTrip(id: number | string) {
    return httpClient.patch(`/admin/trips/${id}/cancel`)
  },
  deleteTrip(id: number | string) {
    return httpClient.delete(`/admin/trips/${id}`)
  },
  getTrashedTrips() {
    return httpClient.get<ApiResponse<any[]>>('/admin/trips/trash')
  },
  restoreTrip(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/admin/trips/${id}/restore`)
  },
  hardDeleteTrip(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/admin/trips/${id}/hard`)
  },
  bulkCreateTrips(items: Record<string, any>[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/trips/bulk', items)
  },
  bulkSoftDeleteTrips(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/trips/bulk-soft-delete', { ids })
  },
  bulkRestoreTrips(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/trips/bulk-restore', { ids })
  },
  bulkHardDeleteTrips(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/admin/trips/bulk-hard-delete', { ids })
  },
  getSystemSettings() {
    return httpClient.get<ApiResponse<SystemSettingsDto>>('/admin/settings')
  },
  updateSystemSettings(payload: Record<string, any>) {
    return httpClient.put<ApiResponse<SystemSettingsDto>>('/admin/settings', payload)
  },
  getAuditLogs(params: AuditLogQueryParams) {
    return httpClient.get<ApiResponse<PageResponse<AdminAuditLogDto>>>('/admin/audit-logs', { params })
  },
  getAuditRetention() {
    return httpClient.get<ApiResponse<AuditRetentionConfigDto>>('/admin/audit-logs/retention')
  },
  updateAuditRetention(retentionDays: number) {
    return httpClient.put<ApiResponse<AuditRetentionConfigDto>>('/admin/audit-logs/retention', { retentionDays })
  }
}
