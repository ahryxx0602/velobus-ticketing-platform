package com.ticket.partner.infrastructure.persistence.repository;

import com.ticket.partner.domain.model.OperatorStatus;
import com.ticket.partner.infrastructure.persistence.entity.BusOperatorJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataBusOperatorRepository extends JpaRepository<BusOperatorJpaEntity, Long> {
    @Query("SELECT o FROM BusOperatorJpaEntity o WHERE o.userId = :userId AND o.deletedAt IS NULL")
    Optional<BusOperatorJpaEntity> findByUserId(@Param("userId") Long userId);

    @Query("SELECT o FROM BusOperatorJpaEntity o WHERE o.status = :status AND o.deletedAt IS NULL")
    List<BusOperatorJpaEntity> findByStatus(@Param("status") OperatorStatus status);

    @Query("SELECT COUNT(o) > 0 FROM BusOperatorJpaEntity o WHERE o.taxCode = :taxCode AND o.deletedAt IS NULL")
    boolean existsByTaxCode(@Param("taxCode") String taxCode);

    List<BusOperatorJpaEntity> findAllByDeletedAtIsNull();
    Optional<BusOperatorJpaEntity> findByIdAndDeletedAtIsNull(Long id);
    List<BusOperatorJpaEntity> findAllByDeletedAtIsNotNullOrderByDeletedAtDesc();
}
