import httpClient from '@/shared/api/httpClient'
import type {
  ApiResponse,
  AuditLogQueryParams,
  BulkActionResult,
  PageResponse,
  PersonalActivityLogDto,
} from '@/types/api'
import type {
  BannerDto,
  DriverDto,
  OperatorDto,
  PartnerTripResponse,
  PartnerWalletDto,
  PartnerWalletTransactionDto,
  VehicleDto,
  WithdrawalRequestDto,
} from '@/types/partner'

export const partnerApi = {
  // Operator Profile
  registerOperator(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<OperatorDto>>('/partners/register', payload)
  },
  getProfile() {
    return httpClient.get<ApiResponse<OperatorDto>>('/partners/me')
  },
  updateProfile(payload: Record<string, any>) {
    return httpClient.put<ApiResponse<OperatorDto>>('/partners/me', payload)
  },

  // Vehicle Fleet
  getVehicles() {
    return httpClient.get<ApiResponse<VehicleDto[]>>('/partners/vehicles')
  },
  createVehicle(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<VehicleDto>>('/partners/vehicles', payload)
  },
  updateVehicle(id: number | string, payload: Record<string, any>) {
    return httpClient.put<ApiResponse<VehicleDto>>(`/partners/vehicles/${id}`, payload)
  },
  setVehicleMaintenance(id: number | string) {
    return httpClient.put<ApiResponse<VehicleDto>>(`/partners/vehicles/${id}/maintenance`)
  },
  activateVehicle(id: number | string) {
    return httpClient.put<ApiResponse<VehicleDto>>(`/partners/vehicles/${id}/activate`)
  },
  deleteVehicle(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/partners/vehicles/${id}`)
  },
  getTrashedVehicles() {
    return httpClient.get<ApiResponse<VehicleDto[]>>('/partners/vehicles/trash')
  },
  restoreVehicle(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/partners/vehicles/${id}/restore`)
  },
  bulkCreateVehicles(items: Record<string, any>[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/vehicles/bulk', items)
  },
  bulkSetVehicleStatus(ids: number[], maintenance: boolean) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/vehicles/bulk-status', { ids, maintenance })
  },
  bulkSoftDeleteVehicles(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/vehicles/bulk-soft-delete', { ids })
  },
  bulkRestoreVehicles(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/vehicles/bulk-restore', { ids })
  },

  // Drivers
  getDrivers() {
    return httpClient.get<ApiResponse<DriverDto[]>>('/partners/drivers')
  },
  createDriver(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<DriverDto>>('/partners/drivers', payload)
  },
  updateDriver(id: number | string, payload: Record<string, any>) {
    return httpClient.put<ApiResponse<DriverDto>>(`/partners/drivers/${id}`, payload)
  },
  deleteDriver(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/partners/drivers/${id}`)
  },
  getTrashedDrivers() {
    return httpClient.get<ApiResponse<DriverDto[]>>('/partners/drivers/trash')
  },
  restoreDriver(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/partners/drivers/${id}/restore`)
  },
  bulkCreateDrivers(items: Record<string, any>[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/drivers/bulk', items)
  },
  bulkSoftDeleteDrivers(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/drivers/bulk-soft-delete', { ids })
  },
  bulkRestoreDrivers(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/drivers/bulk-restore', { ids })
  },

  // Trips
  getMyTrips(params?: Record<string, any>) {
    return httpClient.get<ApiResponse<PartnerTripResponse[]>>('/partners/trips', { params })
  },
  createPartnerTrip(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<PartnerTripResponse>>('/partners/trips', payload)
  },
  bulkCreateTrips(items: Record<string, any>[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/trips/bulk', items)
  },

  // Fintech Escrow & Wallet
  getWallet() {
    return httpClient.get<ApiResponse<PartnerWalletDto>>('/partners/wallet')
  },
  getWalletTransactions() {
    return httpClient.get<ApiResponse<PartnerWalletTransactionDto[]>>('/partners/wallet/transactions')
  },
  requestWithdrawal(payload: Record<string, any>, idempotencyKey?: string) {
    const key = idempotencyKey || payload?.idempotencyKey
    const config = key && String(key).trim()
      ? { headers: { 'Idempotency-Key': String(key).trim() } }
      : undefined
    return httpClient.post<ApiResponse<WithdrawalRequestDto>>('/partners/wallet/withdraw', payload, config)
  },
  getWithdrawals() {
    return httpClient.get<ApiResponse<WithdrawalRequestDto[]>>('/partners/wallet/withdrawals')
  },

  // Banners
  getMyBanners() {
    return httpClient.get<ApiResponse<BannerDto[]>>('/partners/banners')
  },
  createBanner(payload: Record<string, any>) {
    return httpClient.post<ApiResponse<BannerDto>>('/partners/banners', payload)
  },
  deleteBanner(id: number | string) {
    return httpClient.delete<ApiResponse<void>>(`/partners/banners/${id}`)
  },
  getTrashedBanners() {
    return httpClient.get<ApiResponse<BannerDto[]>>('/partners/banners/trash')
  },
  restoreBanner(id: number | string) {
    return httpClient.post<ApiResponse<void>>(`/partners/banners/${id}/restore`)
  },
  bulkSoftDeleteBanners(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/banners/bulk-soft-delete', { ids })
  },
  bulkRestoreBanners(ids: number[]) {
    return httpClient.post<ApiResponse<BulkActionResult>>('/partners/banners/bulk-restore', { ids })
  },

  // Activity Logs
  getMyActivityLogs(params: Omit<AuditLogQueryParams, 'scope'>) {
    return httpClient.get<ApiResponse<PageResponse<PersonalActivityLogDto>>>('/partners/activity-logs', { params })
  },
}
