package com.ticket.catalog.infrastructure.persistence.repository;

import com.ticket.catalog.infrastructure.persistence.entity.StationJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataStationRepository extends JpaRepository<StationJpaEntity, Long> {
    @Query("SELECT s FROM StationJpaEntity s WHERE s.code = :code AND s.deletedAt IS NULL")
    Optional<StationJpaEntity> findByCode(@Param("code") String code);

    @Query("SELECT COUNT(s) > 0 FROM StationJpaEntity s WHERE s.code = :code AND s.deletedAt IS NULL")
    boolean existsByCode(@Param("code") String code);

    @Query("SELECT s FROM StationJpaEntity s WHERE s.deletedAt IS NULL ORDER BY s.city ASC, s.code ASC")
    List<StationJpaEntity> findAllByOrderByCityAscCodeAsc();

    Optional<StationJpaEntity> findByIdAndDeletedAtIsNull(Long id);
    List<StationJpaEntity> findAllByDeletedAtIsNotNullOrderByDeletedAtDesc();
}
