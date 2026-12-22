package com.ticket.batch.reconciliation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SpringDataReconciliationRunRepository extends JpaRepository<ReconciliationRunJpaEntity, Long> {
    Optional<ReconciliationRunJpaEntity> findByFileChecksumSha256(String fileChecksumSha256);
    Page<ReconciliationRunJpaEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
