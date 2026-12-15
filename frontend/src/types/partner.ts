/**
 * VeloBus Partner & Escrow Types
 * Strictly synchronized with Backend DTOs in context-partner:
 * - OperatorResponse.java
 * - WalletResponse.java
 * - WalletTransactionResponse.java
 * - VehicleResponse.java
 * - DriverResponse.java
 * - WithdrawalResponse.java
 * - PartnerTripResponse.java
 * - BannerResponse.java
 */

export type OperatorStatus = 'PENDING_APPROVAL' | 'ACTIVE' | 'SUSPENDED' | 'REJECTED'

export type WalletTransactionType =
  | 'TICKET_ESCROW_CREDIT'
  | 'TRIP_SETTLEMENT'
  | 'WITHDRAWAL_LOCK'
  | 'WITHDRAWAL_PAYOUT'
  | 'WITHDRAWAL_REFUND'
  | 'REFUND_REVERSAL'

export type VehicleType = 'SEAT' | 'SLEEPER' | 'LIMOUSINE'

export type VehicleStatus = 'ACTIVE' | 'MAINTENANCE' | 'INACTIVE'

export type DriverStatus = 'ACTIVE' | 'INACTIVE'

export type WithdrawalStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export type BannerPosition = 'HOMEPAGE_HERO' | 'HOMEPAGE_BANNER' | 'SEARCH_SIDEBAR'

export type BannerStatus = 'PENDING_APPROVAL' | 'ACTIVE' | 'REJECTED' | 'EXPIRED'

export interface OperatorDto {
  id: number
  userId: number
  businessName: string
  brandName: string
  taxCode?: string | null
  contactPhone?: string | null
  contactEmail?: string | null
  logoUrl?: string | null
  description?: string | null
  commissionRate?: number | null
  status: OperatorStatus
  rejectionReason?: string | null
  createdAt?: string
}

export interface PartnerWalletDto {
  id: number
  operatorId: number
  availableBalance: number
  pendingSettlementBalance: number
  lockedBalance: number
  debtBalance: number
  currency: string
}

export interface PartnerWalletTransactionDto {
  id: number
  walletId: number
  operatorId: number
  bookingId?: number | null
  tripId?: number | null
  paymentReference?: string | null
  transactionType: WalletTransactionType
  grossAmount: number
  commissionRate?: number | null
  commissionAmount?: number | null
  netAmount: number
  balanceBefore?: number | null
  balanceAfter?: number | null
  description?: string | null
  createdAt: string
}

export interface VehicleDto {
  id: number
  operatorId: number
  plateNumber: string
  modelName?: string | null
  vehicleType: VehicleType
  totalSeats: number
  seatRows: number
  seatsPerRow: number
  vipRows?: number | null
  status: VehicleStatus
}

export interface DriverDto {
  id: number
  operatorId: number
  fullName: string
  phone: string
  licenseNumber: string
  status: DriverStatus
}

export interface WithdrawalRequestDto {
  id: number
  operatorId: number
  amount: number
  bankName: string
  accountNumber: string
  accountHolderName: string
  status: WithdrawalStatus
  adminNote?: string | null
  processedByAdminId?: number | null
  processedAt?: string | null
  idempotencyKey?: string | null
  createdAt: string
}

export interface PartnerTripResponse {
  id: number
  tripCode: string
  operatorId: number
  vehicleId: number
  departureStationId: number
  arrivalStationId: number
  departureTime: string
  arrivalTime: string
  basePrice: number
  status: string
}

export interface BannerDto {
  id: number
  operatorId?: number | null
  title: string
  imageUrl: string
  targetUrl?: string | null
  position: BannerPosition
  startDate?: string | null
  endDate?: string | null
  priority?: number | null
  status: BannerStatus
  rejectionReason?: string | null
  createdAt?: string
}
