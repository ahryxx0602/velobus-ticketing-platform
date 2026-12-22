package com.ticket.partner.application.listener;

import com.ticket.partner.application.usecase.PartnerQueryService;
import com.ticket.partner.domain.model.OperatorWallet;
import com.ticket.partner.domain.model.WalletTransaction;
import com.ticket.partner.domain.model.WalletTransactionType;
import com.ticket.partner.domain.port.OperatorWalletRepository;
import com.ticket.partner.domain.port.PartnerCatalogPort;
import com.ticket.partner.domain.port.WalletTransactionRepository;
import com.ticket.shared.event.BookingRefundedEvent;
import com.ticket.shared.event.PaymentConfirmedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class PartnerPaymentEventListener {

    private final PartnerCatalogPort partnerCatalogPort;
    private final PartnerQueryService partnerQueryService;
    private final OperatorWalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @com.ticket.shared.annotation.MonitorPerformance(metricName = "velobus.partner.escrow_credit", slowThresholdMs = 500)
    @com.ticket.shared.annotation.RetryOnOptimisticLock(maxAttempts = 3, initialBackoffMs = 30, maxBackoffMs = 200)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPaymentConfirmed(PaymentConfirmedEvent event) {
        log.info("Received PaymentConfirmedEvent: BookingRef={}, TripId={}, Amount={}",
                event.bookingReference(), event.tripId(), event.totalAmount());

        if (event.tripId() == null) {
            return;
        }

        Optional<Long> operatorIdOpt = partnerCatalogPort.findOperatorIdByTripId(event.tripId());
        if (operatorIdOpt.isEmpty()) {
            log.debug("Trip ID={} is not assigned to any bus operator. Skipping partner wallet escrow.", event.tripId());
            return;
        }

        Long operatorId = operatorIdOpt.get();
        BigDecimal grossAmount = event.totalAmount() != null ? event.totalAmount() : BigDecimal.ZERO;
        if (grossAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        // BE-PAY-002: Chốt chặn Idempotency cấp Ví Ký Quỹ — không cộng tiền 2 lần cho cùng một bookingId
        if (event.bookingId() != null && transactionRepository.existsByBookingIdAndTransactionType(
                event.bookingId(), WalletTransactionType.TICKET_ESCROW_CREDIT)) {
            log.warn("Duplicate TICKET_ESCROW_CREDIT ignored for already credited bookingId={}, paymentRef={}",
                    event.bookingId(), event.paymentReference());
            return;
        }

        BigDecimal rate = partnerQueryService.getEffectiveCommissionRate(operatorId);
        BigDecimal commissionAmount = grossAmount.multiply(rate)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        BigDecimal netAmount = grossAmount.subtract(commissionAmount);

        // Atomic SQL Update vào ví (ADR-15)
        walletRepository.creditPendingAtomic(operatorId, netAmount);

        OperatorWallet wallet = walletRepository.findByOperatorId(operatorId).orElse(null);
        Long walletId = wallet != null ? wallet.getId() : null;
        BigDecimal currentBal = wallet != null ? wallet.getAvailableBalance() : BigDecimal.ZERO;

        WalletTransaction tx = WalletTransaction.builder()
                .walletId(walletId)
                .operatorId(operatorId)
                .tripId(event.tripId())
                .bookingId(event.bookingId())
                .paymentReference(event.paymentReference())
                .transactionType(WalletTransactionType.TICKET_ESCROW_CREDIT)
                .grossAmount(grossAmount)
                .commissionRate(rate)
                .commissionAmount(commissionAmount)
                .netAmount(netAmount)
                .balanceAfter(currentBal)
                .description("Ticket sale escrow credit. Gross: " + grossAmount + " VND, Rate: " + rate + "%, Net: " + netAmount + " VND")
                .build();
        transactionRepository.save(tx);

        log.info("Escrow pending credited: Operator ID={}, Net Amount={}, Rate={}% for Booking #{}",
                operatorId, netAmount, rate, event.bookingReference());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @com.ticket.shared.annotation.MonitorPerformance(metricName = "velobus.partner.refund_deduction", slowThresholdMs = 500)
    @com.ticket.shared.annotation.RetryOnOptimisticLock(maxAttempts = 3, initialBackoffMs = 30, maxBackoffMs = 200)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onBookingRefunded(BookingRefundedEvent event) {
        log.info("Received BookingRefundedEvent: BookingRef={}, TripId={}, RefundAmount={}",
                event.bookingReference(), event.tripId(), event.refundAmount());

        if (event.tripId() == null) {
            return;
        }

        // BE-CRIT-02: Idempotency guard — prevent double REFUND_REVERSAL deduction for the same bookingId
        if (event.bookingId() != null && transactionRepository.existsByBookingIdAndTransactionType(
                event.bookingId(), WalletTransactionType.REFUND_REVERSAL)) {
            log.warn("Duplicate REFUND_REVERSAL ignored for already refunded bookingId={}", event.bookingId());
            return;
        }

        BigDecimal grossRefund = event.refundAmount() != null ? event.refundAmount() : BigDecimal.ZERO;
        if (grossRefund.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        Optional<Long> operatorIdOpt = partnerCatalogPort.findOperatorIdByTripId(event.tripId());
        if (operatorIdOpt.isEmpty()) {
            return;
        }

        Long operatorId = operatorIdOpt.get();
        // BE-HIGH-01: Acquire pessimistic row lock on OperatorWallet before mutating balance
        OperatorWallet wallet = walletRepository.findByOperatorIdForUpdate(operatorId).orElse(null);
        if (wallet == null) {
            log.error("Cannot deduct refund: Operator ID={} wallet not found", operatorId);
            return;
        }

        // BE-CRIT-02: Use historical commission rate from original TICKET_ESCROW_CREDIT ledger entry
        BigDecimal rate = (event.bookingId() != null)
                ? transactionRepository.findByBookingIdAndTransactionType(
                                event.bookingId(), WalletTransactionType.TICKET_ESCROW_CREDIT)
                        .map(WalletTransaction::getCommissionRate)
                        .orElseGet(() -> partnerQueryService.getEffectiveCommissionRate(operatorId))
                : partnerQueryService.getEffectiveCommissionRate(operatorId);

        BigDecimal commissionPortion = grossRefund.multiply(rate)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        BigDecimal netDeduction = grossRefund.subtract(commissionPortion);

        BigDecimal balanceBefore = wallet.getAvailableBalance();
        boolean isSettled = partnerCatalogPort.isTripSettled(event.tripId());
        wallet.refundDeduction(netDeduction, !isSettled);
        walletRepository.save(wallet);

        WalletTransaction tx = WalletTransaction.builder()
                .walletId(wallet.getId())
                .operatorId(operatorId)
                .tripId(event.tripId())
                .bookingId(event.bookingId())
                .transactionType(WalletTransactionType.REFUND_REVERSAL)
                .grossAmount(grossRefund)
                .commissionRate(rate)
                .commissionAmount(commissionPortion)
                .netAmount(netDeduction.negate())
                .balanceBefore(balanceBefore)
                .balanceAfter(wallet.getAvailableBalance())
                .description("Refund deduction. Net deduction: " + netDeduction + " VND, Trip Settled: " + isSettled)
                .build();
        transactionRepository.save(tx);

        log.info("Refund deducted from wallet: Operator ID={}, Net={}, Rate={}%, Trip Settled={}, New Debt={}",
                operatorId, netDeduction, rate, isSettled, wallet.getDebtBalance());
    }
}
