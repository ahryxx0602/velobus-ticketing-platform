package com.ticket.batch.reconciliation;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "reconciliation_runs", indexes = {
        @Index(name = "idx_reconcile_date_status", columnList = "statement_date, status")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconciliationRunJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "statement_date", nullable = false)
    private LocalDate statementDate;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "file_checksum_sha256", nullable = false, unique = true, length = 64)
    private String fileChecksumSha256;

    @Column(name = "storage_path", nullable = false, length = 500)
    private String storagePath;

    @Column(name = "triggered_by", nullable = false, length = 100)
    private String triggeredBy;

    @Column(name = "batch_job_execution_id")
    private Long batchJobExecutionId;

    @Column(name = "dispatch_owner", length = 64)
    private String dispatchOwner;

    @Column(name = "dispatch_lease_until")
    private LocalDateTime dispatchLeaseUntil;

    @Column(nullable = false, length = 30)
    private String status; // QUEUED | RUNNING | COMPLETED | FAILED

    @Column(name = "total_rows", nullable = false)
    @Builder.Default
    private int totalRows = 0;

    @Column(name = "matched_count", nullable = false)
    @Builder.Default
    private int matchedCount = 0;

    @Column(name = "discrepancy_count", nullable = false)
    @Builder.Default
    private int discrepancyCount = 0;

    @Column(name = "skipped_count", nullable = false)
    @Builder.Default
    private int skippedCount = 0;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
