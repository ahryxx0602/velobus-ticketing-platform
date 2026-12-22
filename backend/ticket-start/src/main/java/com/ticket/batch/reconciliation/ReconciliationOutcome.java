package com.ticket.batch.reconciliation;

import lombok.Builder;

import java.math.BigDecimal;

@Builder
public record ReconciliationOutcome(
        String discrepancyType, // MATCHED | STATUS_MISMATCH_PAID_AT_VNPAY | AMOUNT_MISMATCH | MISSING_IN_SYSTEM
        Long paymentId,
        String paymentReference,
        String vnpayTransactionNo,
        String systemStatus,
        String vnpayResponseCode,
        BigDecimal systemAmount,
        BigDecimal vnpayAmount
) {
    public boolean isMatched() {
        return "MATCHED".equals(discrepancyType);
    }
}
