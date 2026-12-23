package com.ticket.partner.infrastructure.persistence.repository;

import com.ticket.partner.infrastructure.persistence.entity.VehicleJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataVehicleRepository extends JpaRepository<VehicleJpaEntity, Long> {
    @Query("SELECT v FROM VehicleJpaEntity v WHERE v.id = :id AND v.operatorId = :operatorId AND v.deletedAt IS NULL")
    Optional<VehicleJpaEntity> findByIdAndOperatorId(@Param("id") Long id, @Param("operatorId") Long operatorId);

    @Query("SELECT v FROM VehicleJpaEntity v WHERE v.operatorId = :operatorId AND v.deletedAt IS NULL")
    List<VehicleJpaEntity> findByOperatorId(@Param("operatorId") Long operatorId);

    @Query("SELECT COUNT(v) > 0 FROM VehicleJpaEntity v WHERE v.plateNumber = :plateNumber AND v.deletedAt IS NULL")
    boolean existsByPlateNumber(@Param("plateNumber") String plateNumber);

    Optional<VehicleJpaEntity> findByIdAndDeletedAtIsNull(Long id);
    List<VehicleJpaEntity> findByOperatorIdAndDeletedAtIsNotNullOrderByDeletedAtDesc(Long operatorId);
}
