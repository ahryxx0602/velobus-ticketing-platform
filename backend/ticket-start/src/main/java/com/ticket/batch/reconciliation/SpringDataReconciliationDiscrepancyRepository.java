package com.ticket.batch.reconciliation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SpringDataReconciliationDiscrepancyRepository extends JpaRepository<ReconciliationDiscrepancyJpaEntity, Long> {
    Page<ReconciliationDiscrepancyJpaEntity> findByRunIdOrderByIdAsc(Long runId, Pageable pageable);
    boolean existsByRunIdAndPaymentReferenceAndDiscrepancyType(Long runId, String paymentReference, String discrepancyType);
    boolean existsByRunIdAndPaymentReference(Long runId, String paymentReference);
    int countByRunId(Long runId);
    int countByRunIdAndDiscrepancyType(Long runId, String discrepancyType);
}
