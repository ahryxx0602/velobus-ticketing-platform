package com.ticket.partner.infrastructure.persistence.repository;

import com.ticket.partner.domain.model.WithdrawalStatus;
import com.ticket.partner.infrastructure.persistence.entity.WithdrawalRequestJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataWithdrawalRequestRepository extends JpaRepository<WithdrawalRequestJpaEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM WithdrawalRequestJpaEntity r WHERE r.id = :id")
    Optional<WithdrawalRequestJpaEntity> findByIdForUpdate(@Param("id") Long id);

    List<WithdrawalRequestJpaEntity> findByOperatorIdOrderByCreatedAtDesc(Long operatorId);
    List<WithdrawalRequestJpaEntity> findByStatusOrderByCreatedAtDesc(WithdrawalStatus status);
    Optional<WithdrawalRequestJpaEntity> findByOperatorIdAndIdempotencyKey(Long operatorId, String idempotencyKey);
}
