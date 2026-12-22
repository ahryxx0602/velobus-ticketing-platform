package com.ticket.partner.infrastructure.scheduler;

import com.ticket.partner.application.service.PartnerAdminServiceImpl;
import com.ticket.partner.application.usecase.PartnerQueryService;
import com.ticket.partner.domain.model.OperatorWallet;
import com.ticket.partner.domain.model.SystemSetting;
import com.ticket.partner.domain.model.WalletTransaction;
import com.ticket.partner.domain.model.WalletTransactionType;
import com.ticket.partner.domain.port.OperatorWalletRepository;
import com.ticket.partner.domain.port.PartnerCatalogPort;
import com.ticket.partner.domain.port.SystemSettingRepository;
import com.ticket.partner.domain.port.UnsettledTripDto;
import com.ticket.partner.domain.port.WalletTransactionRepository;
import com.ticket.shared.annotation.DistributedScheduledLock;
import com.ticket.shared.annotation.MonitorPerformance;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.lang.Nullable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
public class EscrowSettlementScheduler {

    private static final long DEFAULT_SETTLEMENT_DELAY_HOURS = 2L;
    private static final int SETTLEMENT_BATCH_SIZE = 100;
    private static final int MAX_BATCHES_PER_CYCLE = 10;

    private final PartnerCatalogPort partnerCatalogPort;
    private final PartnerQueryService partnerQueryService;
    private final OperatorWalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;
    private final SystemSettingRepository systemSettingRepository;
    private final TransactionTemplate transactionTemplate;

    @Autowired
    public EscrowSettlementScheduler(PartnerCatalogPort partnerCatalogPort,
                                     PartnerQueryService partnerQueryService,
                                     OperatorWalletRepository walletRepository,
                                     WalletTransactionRepository transactionRepository,
                                     @Nullable SystemSettingRepository systemSettingRepository,
                                     @Nullable PlatformTransactionManager transactionManager) {
        this.partnerCatalogPort = partnerCatalogPort;
        this.partnerQueryService = partnerQueryService;
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
        this.systemSettingRepository = systemSettingRepository;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public EscrowSettlementScheduler(PartnerCatalogPort partnerCatalogPort,
                                     PartnerQueryService partnerQueryService,
                                     OperatorWalletRepository walletRepository,
                                     WalletTransactionRepository transactionRepository,
                                     @Nullable SystemSettingRepository systemSettingRepository) {
        this(partnerCatalogPort, partnerQueryService, walletRepository, transactionRepository, systemSettingRepository, null);
    }

    public EscrowSettlementScheduler(PartnerCatalogPort partnerCatalogPort,
                                     PartnerQueryService partnerQueryService,
                                     OperatorWalletRepository walletRepository,
                                     WalletTransactionRepository transactionRepository) {
        this(partnerCatalogPort, partnerQueryService, walletRepository, transactionRepository, null, null);
    }

    @Scheduled(fixedDelay = 60000)
    @MonitorPerformance(metricName = "velobus.scheduler.escrow_settlement", slowThresholdMs = 2000)
    @DistributedScheduledLock(key = "escrow-settlement", leaseSeconds = 55, minHoldSeconds = 10)
    public void processEscrowSettlements() {
        // BE-MED-03: Read ESCROW_SETTLEMENT_DELAY_HOURS dynamically from system_settings (fallback 2 hours)
        long settlementDelayHours = resolveSettlementDelayHours();
        LocalDateTime threshold = LocalDateTime.now().minusHours(settlementDelayHours);
        long afterTripId = 0L;

        for (int batch = 0; batch < MAX_BATCHES_PER_CYCLE; batch++) {
            List<UnsettledTripDto> unsettledTrips = partnerCatalogPort.findUnsettledTripsBeforeAfterId(
                    threshold, afterTripId, SETTLEMENT_BATCH_SIZE);
            if (unsettledTrips == null || unsettledTrips.isEmpty()) {
                break;
            }

            log.info("Found {} completed trips ready for escrow settlement (batch {}/{}, afterTripId={}, departure <= {})",
                    unsettledTrips.size(), batch + 1, MAX_BATCHES_PER_CYCLE, afterTripId, threshold);

            long maxSeenTripId = afterTripId;
            for (UnsettledTripDto trip : unsettledTrips) {
                if (trip.tripId() != null && trip.tripId() > maxSeenTripId) {
                    maxSeenTripId = trip.tripId();
                }
                try {
                    if (transactionTemplate != null) {
                        // Execute each trip in its own independent Spring transaction (avoids self-invocation bypassing @Transactional)
                        transactionTemplate.executeWithoutResult(status -> settleTrip(trip));
                    } else {
                        settleTrip(trip);
                    }
                } catch (Exception ex) {
                    log.error("Failed to settle trip ID={}: {}", trip.tripId(), ex.getMessage(), ex);
                }
            }

            if (unsettledTrips.size() < SETTLEMENT_BATCH_SIZE || maxSeenTripId <= afterTripId) {
                break;
            }
            afterTripId = maxSeenTripId;
        }
    }

    @Transactional
    public void settleTrip(UnsettledTripDto trip) {
        Long tripId = trip.tripId();
        Long operatorId = trip.operatorId();

        if (operatorId == null) {
            partnerCatalogPort.markTripSettledIfUnsettled(tripId);
            return;
        }

        // BE-HIGH-01 & TOCTOU fix: Acquire pessimistic write lock on wallet row FIRST before reading
        // wallet_transactions ledger or bookings, ensuring the InnoDB REPEATABLE READ snapshot and
        // ledger calculation occur strictly AFTER acquiring exclusive wallet ownership.
        // Lock order matches PartnerPaymentEventListener.onBookingRefunded (OperatorWallet -> trips).
        OperatorWallet wallet = walletRepository.findByOperatorIdForUpdate(operatorId).orElse(null);
        if (wallet == null) {
            log.error("Cannot settle trip ID={}: Operator ID={} wallet not found", tripId, operatorId);
            return;
        }

        // BE-CRIT-02: Calculate exact net pending escrow directly from the immutable wallet_transactions ledger
        // so partial refunds and mid-flight commission rate changes never leave funds stuck or drifted.
        List<WalletTransaction> escrowLedger = transactionRepository.findByTripIdAndTransactionTypeIn(
                tripId,
                List.of(WalletTransactionType.TICKET_ESCROW_CREDIT, WalletTransactionType.REFUND_REVERSAL)
        );

        BigDecimal grossSales;
        BigDecimal commission;
        BigDecimal netAmount;
        BigDecimal rate;

        if (escrowLedger != null && !escrowLedger.isEmpty()) {
            BigDecimal creditGross = BigDecimal.ZERO;
            BigDecimal creditCommission = BigDecimal.ZERO;
            BigDecimal creditNet = BigDecimal.ZERO;
            BigDecimal refundGross = BigDecimal.ZERO;
            BigDecimal refundCommission = BigDecimal.ZERO;
            BigDecimal refundNet = BigDecimal.ZERO;

            for (WalletTransaction tx : escrowLedger) {
                if (tx.getTransactionType() == WalletTransactionType.TICKET_ESCROW_CREDIT) {
                    if (tx.getGrossAmount() != null) creditGross = creditGross.add(tx.getGrossAmount());
                    if (tx.getCommissionAmount() != null) creditCommission = creditCommission.add(tx.getCommissionAmount());
                    if (tx.getNetAmount() != null) creditNet = creditNet.add(tx.getNetAmount());
                } else if (tx.getTransactionType() == WalletTransactionType.REFUND_REVERSAL) {
                    if (tx.getGrossAmount() != null) refundGross = refundGross.add(tx.getGrossAmount().abs());
                    if (tx.getCommissionAmount() != null) refundCommission = refundCommission.add(tx.getCommissionAmount().abs());
                    if (tx.getNetAmount() != null) refundNet = refundNet.add(tx.getNetAmount().abs());
                }
            }

            netAmount = creditNet.subtract(refundNet);
            grossSales = creditGross.subtract(refundGross).max(BigDecimal.ZERO);
            commission = creditCommission.subtract(refundCommission).max(BigDecimal.ZERO);

            if (netAmount.compareTo(BigDecimal.ZERO) <= 0) {
                boolean acquired = partnerCatalogPort.markTripSettledIfUnsettled(tripId);
                if (!acquired) {
                    log.warn("Trip ID={} is already settled or in-progress by another instance. Skipping.", tripId);
                    return;
                }
                log.info("Trip ID={} has zero net escrow balance after refunds. Marked SETTLED without balance change.", tripId);
                return;
            }

            rate = grossSales.compareTo(BigDecimal.ZERO) > 0
                    ? commission.multiply(BigDecimal.valueOf(100)).divide(grossSales, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
        } else {
            // Safe fallback for legacy seed data without wallet_transactions entries
            grossSales = partnerCatalogPort.getTotalTicketSalesByTripId(tripId);
            if (grossSales == null || grossSales.compareTo(BigDecimal.ZERO) <= 0) {
                boolean acquired = partnerCatalogPort.markTripSettledIfUnsettled(tripId);
                if (!acquired) {
                    log.warn("Trip ID={} is already settled or in-progress by another instance. Skipping.", tripId);
                    return;
                }
                log.info("Trip ID={} has zero ticket sales. Marked SETTLED without balance change.", tripId);
                return;
            }
            rate = partnerQueryService.getEffectiveCommissionRate(operatorId);
            commission = grossSales.multiply(rate)
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
            netAmount = grossSales.subtract(commission);
        }

        // Atomic Check-and-Set: Chỉ worker nào chuyển trạng thái UNSETTLED -> SETTLED thành công mới được cộng tiền ví (ADR-14)
        boolean acquired = partnerCatalogPort.markTripSettledIfUnsettled(tripId);
        if (!acquired) {
            log.warn("Trip ID={} is already settled or in-progress by another instance. Skipping.", tripId);
            return;
        }

        BigDecimal balanceBefore = wallet.getAvailableBalance();

        // Chuyển tiền từ pending_settlement sang available_balance (tự động cấn trừ nợ nếu có)
        wallet.settleToAvailable(netAmount);
        walletRepository.save(wallet);

        long settlementDelayHours = resolveSettlementDelayHours();
        WalletTransaction tx = WalletTransaction.builder()
                .walletId(wallet.getId())
                .operatorId(operatorId)
                .tripId(tripId)
                .transactionType(WalletTransactionType.TRIP_SETTLEMENT)
                .grossAmount(grossSales)
                .commissionRate(rate)
                .commissionAmount(commission)
                .netAmount(netAmount)
                .balanceBefore(balanceBefore)
                .balanceAfter(wallet.getAvailableBalance())
                .description("Trip completed escrow settlement (+" + settlementDelayHours + "h after departure). Net credited to available balance.")
                .build();
        transactionRepository.save(tx);

        log.info("Successfully settled trip ID={} for operator ID={}: Gross={}, Rate={}%, Net={}, AvailBal={}, DebtBal={}",
                tripId, operatorId, grossSales, rate, netAmount, wallet.getAvailableBalance(), wallet.getDebtBalance());
    }

    private long resolveSettlementDelayHours() {
        if (systemSettingRepository == null) {
            return DEFAULT_SETTLEMENT_DELAY_HOURS;
        }
        return systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_ESCROW_SETTLEMENT_DELAY_HOURS)
                .map(SystemSetting::getSettingValue)
                .map(val -> {
                    if (val == null || val.isBlank()) {
                        return DEFAULT_SETTLEMENT_DELAY_HOURS;
                    }
                    try {
                        long parsed = Long.parseLong(val.trim());
                        return parsed >= 0 ? parsed : DEFAULT_SETTLEMENT_DELAY_HOURS;
                    } catch (NumberFormatException ex) {
                        log.warn("Invalid ESCROW_SETTLEMENT_DELAY_HOURS setting value '{}', falling back to {} hours",
                                val, DEFAULT_SETTLEMENT_DELAY_HOURS);
                        return DEFAULT_SETTLEMENT_DELAY_HOURS;
                    }
                })
                .orElse(DEFAULT_SETTLEMENT_DELAY_HOURS);
    }
}
