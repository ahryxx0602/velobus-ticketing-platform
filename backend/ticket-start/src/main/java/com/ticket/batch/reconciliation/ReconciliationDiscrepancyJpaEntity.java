package com.ticket.batch.reconciliation;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "reconciliation_discrepancies",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_discrepancy_run_ref_type",
                        columnNames = {"run_id", "payment_reference", "discrepancy_type"}
                )
        },
        indexes = {
                @Index(name = "idx_discrepancy_run", columnList = "run_id"),
                @Index(name = "idx_discrepancy_payment", columnList = "payment_id")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconciliationDiscrepancyJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "payment_id")
    private Long paymentId;

    @Column(name = "payment_reference", nullable = false, length = 50)
    private String paymentReference;

    @Column(name = "vnpay_transaction_no", length = 100)
    private String vnpayTransactionNo;

    @Column(name = "discrepancy_type", nullable = false, length = 40)
    private String discrepancyType;

    @Column(name = "system_status", length = 30)
    private String systemStatus;

    @Column(name = "vnpay_response_code", length = 20)
    private String vnpayResponseCode;

    @Column(name = "system_amount", precision = 12, scale = 2)
    private BigDecimal systemAmount;

    @Column(name = "vnpay_amount", precision = 12, scale = 2)
    private BigDecimal vnpayAmount;

    @Column(nullable = false)
    @Builder.Default
    private boolean resolved = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
