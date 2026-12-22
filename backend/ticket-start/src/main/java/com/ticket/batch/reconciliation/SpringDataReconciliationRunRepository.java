package com.ticket.batch.reconciliation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface SpringDataReconciliationRunRepository extends JpaRepository<ReconciliationRunJpaEntity, Long> {
    Optional<ReconciliationRunJpaEntity> findByFileChecksumSha256(String fileChecksumSha256);
    Page<ReconciliationRunJpaEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ReconciliationRunJpaEntity r
            SET r.status = 'QUEUED',
                r.dispatchOwner = :owner,
                r.dispatchLeaseUntil = :leaseUntil,
                r.errorMessage = NULL,
                r.completedAt = NULL
            WHERE r.id = :runId AND r.status = 'FAILED'
            """)
    int claimFailedRunForRestart(
            @Param("runId") Long runId,
            @Param("owner") String owner,
            @Param("leaseUntil") LocalDateTime leaseUntil);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ReconciliationRunJpaEntity r
            SET r.status = 'RUNNING',
                r.batchJobExecutionId = :jobExecutionId,
                r.dispatchOwner = NULL,
                r.dispatchLeaseUntil = NULL,
                r.startedAt = COALESCE(r.startedAt, :now)
            WHERE r.id = :runId
              AND r.status = 'QUEUED'
              AND r.dispatchOwner = :expectedOwner
              AND r.dispatchLeaseUntil >= :now
            """)
    int transitionQueuedToRunningIfOwnerValid(
            @Param("runId") Long runId,
            @Param("expectedOwner") String expectedOwner,
            @Param("now") LocalDateTime now,
            @Param("jobExecutionId") Long jobExecutionId);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ReconciliationRunJpaEntity r
            SET r.status = 'COMPLETED',
                r.totalRows = :totalRows,
                r.matchedCount = :matchedCount,
                r.discrepancyCount = :discrepancyCount,
                r.skippedCount = :skippedCount,
                r.completedAt = :completedAt,
                r.errorMessage = NULL
            WHERE r.id = :runId
              AND r.status = 'RUNNING'
              AND r.batchJobExecutionId = :jobExecutionId
            """)
    int markCompletedIfRunningByExecution(
            @Param("runId") Long runId,
            @Param("jobExecutionId") Long jobExecutionId,
            @Param("totalRows") int totalRows,
            @Param("matchedCount") int matchedCount,
            @Param("discrepancyCount") int discrepancyCount,
            @Param("skippedCount") int skippedCount,
            @Param("completedAt") LocalDateTime completedAt);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ReconciliationRunJpaEntity r
            SET r.status = 'FAILED',
                r.completedAt = :completedAt,
                r.errorMessage = :errorMessage
            WHERE r.id = :runId
              AND r.status = 'RUNNING'
              AND r.batchJobExecutionId = :jobExecutionId
            """)
    int markFailedIfRunningByExecution(
            @Param("runId") Long runId,
            @Param("jobExecutionId") Long jobExecutionId,
            @Param("completedAt") LocalDateTime completedAt,
            @Param("errorMessage") String errorMessage);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ReconciliationRunJpaEntity r
            SET r.status = 'FAILED',
                r.dispatchOwner = NULL,
                r.dispatchLeaseUntil = NULL,
                r.errorMessage = :errorMessage
            WHERE r.id = :runId
              AND r.status = 'QUEUED'
              AND r.dispatchOwner = :expectedOwner
            """)
    int markFailedIfQueuedByOwner(
            @Param("runId") Long runId,
            @Param("expectedOwner") String expectedOwner,
            @Param("errorMessage") String errorMessage);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE ReconciliationRunJpaEntity r
            SET r.status = 'FAILED',
                r.dispatchOwner = NULL,
                r.dispatchLeaseUntil = NULL,
                r.errorMessage = :errorMessage
            WHERE r.id = :runId
              AND r.status = 'QUEUED'
              AND r.dispatchOwner = :staleOwner
              AND r.dispatchLeaseUntil < :now
            """)
    int recoverExpiredQueuedRun(
            @Param("runId") Long runId,
            @Param("staleOwner") String staleOwner,
            @Param("now") LocalDateTime now,
            @Param("errorMessage") String errorMessage);
}
