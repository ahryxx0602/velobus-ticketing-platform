package com.ticket.partner.infrastructure.persistence.repository;

import com.ticket.partner.infrastructure.persistence.entity.DriverJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataDriverRepository extends JpaRepository<DriverJpaEntity, Long> {
    @Query("SELECT d FROM DriverJpaEntity d WHERE d.id = :id AND d.operatorId = :operatorId AND d.deletedAt IS NULL")
    Optional<DriverJpaEntity> findByIdAndOperatorId(@Param("id") Long id, @Param("operatorId") Long operatorId);

    @Query("SELECT d FROM DriverJpaEntity d WHERE d.operatorId = :operatorId AND d.deletedAt IS NULL")
    List<DriverJpaEntity> findByOperatorId(@Param("operatorId") Long operatorId);

    Optional<DriverJpaEntity> findByIdAndDeletedAtIsNull(Long id);
    List<DriverJpaEntity> findByOperatorIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(Long operatorId);
}
