package com.ticket.catalog.infrastructure.persistence.repository;

import com.ticket.catalog.infrastructure.persistence.entity.TripJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataTripRepository extends JpaRepository<TripJpaEntity, Long> {

    @Query("SELECT COUNT(t) > 0 FROM TripJpaEntity t WHERE t.tripCode = :tripCode AND t.deletedAt IS NULL")
    boolean existsByTripCode(@Param("tripCode") String tripCode);

    Optional<TripJpaEntity> findByIdAndDeletedAtIsNull(Long id);
    List<TripJpaEntity> findAllByDeletedAtIsNotNullOrderByDeletedAtDesc();

    @Query("SELECT t FROM TripJpaEntity t " +
           "JOIN FETCH t.departureStation " +
           "JOIN FETCH t.arrivalStation " +
           "WHERE t.deletedAt IS NULL " +
           "ORDER BY t.departureTime DESC")
    List<TripJpaEntity> findAllWithStations();

    @Query("SELECT t FROM TripJpaEntity t " +
           "JOIN FETCH t.departureStation " +
           "JOIN FETCH t.arrivalStation " +
           "WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<TripJpaEntity> findByIdWithStations(@Param("id") Long id);

    @Query("SELECT t FROM TripJpaEntity t " +
           "JOIN FETCH t.departureStation " +
           "JOIN FETCH t.arrivalStation " +
           "WHERE t.tripCode = :tripCode AND t.deletedAt IS NULL")
    Optional<TripJpaEntity> findByTripCodeWithStations(@Param("tripCode") String tripCode);

    @Query("SELECT t FROM TripJpaEntity t " +
           "JOIN FETCH t.departureStation ds " +
           "JOIN FETCH t.arrivalStation as " +
           "WHERE t.deletedAt IS NULL " +
           "AND (:depCity IS NULL OR ds.city = :depCity) " +
           "AND (:arrCity IS NULL OR as.city = :arrCity) " +
           "AND t.status = com.ticket.catalog.domain.model.TripStatus.SCHEDULED " +
           "AND t.departureTime >= :fromTime AND t.departureTime <= :toTime")
    List<TripJpaEntity> searchTrips(
            @Param("depCity") String depCity,
            @Param("arrCity") String arrCity,
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime
    );

    @Query("SELECT COUNT(t) > 0 FROM TripJpaEntity t " +
           "WHERE t.deletedAt IS NULL " +
           "AND t.vehicleId = :vehicleId " +
           "AND (:excludeTripId IS NULL OR t.id != :excludeTripId) " +
           "AND t.departureTime < :end AND t.arrivalTime > :start")
    boolean checkVehicleScheduleOverlap(
            @Param("vehicleId") Long vehicleId,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end,
            @Param("excludeTripId") Long excludeTripId
    );

    @Query("SELECT t FROM TripJpaEntity t " +
           "WHERE t.deletedAt IS NULL " +
           "AND t.status != com.ticket.catalog.domain.model.TripStatus.CANCELLED " +
           "AND t.settlementStatus = 'UNSETTLED' " +
           "AND t.departureTime <= :threshold " +
           "ORDER BY t.operatorId ASC, t.id ASC")
    List<TripJpaEntity> findUnsettledTripsBefore(@Param("threshold") LocalDateTime threshold);

    @Query("SELECT t FROM TripJpaEntity t " +
           "WHERE t.deletedAt IS NULL " +
           "AND t.status != com.ticket.catalog.domain.model.TripStatus.CANCELLED " +
           "AND t.settlementStatus = 'UNSETTLED' " +
           "AND t.departureTime <= :threshold " +
           "ORDER BY t.operatorId ASC, t.id ASC")
    List<TripJpaEntity> findUnsettledTripsBefore(@Param("threshold") LocalDateTime threshold,
                                                 org.springframework.data.domain.Pageable pageable);

    @Query("SELECT t FROM TripJpaEntity t " +
           "WHERE t.deletedAt IS NULL " +
           "AND t.status != com.ticket.catalog.domain.model.TripStatus.CANCELLED " +
           "AND t.settlementStatus = 'UNSETTLED' " +
           "AND t.departureTime <= :threshold " +
           "AND t.id > :afterTripId " +
           "ORDER BY t.id ASC")
    List<TripJpaEntity> findUnsettledTripsBeforeAfterId(@Param("threshold") LocalDateTime threshold,
                                                        @Param("afterTripId") long afterTripId,
                                                        org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE TripJpaEntity t SET t.settlementStatus = 'SETTLED' WHERE t.id = :tripId AND t.settlementStatus = 'UNSETTLED'")
    int markTripSettledIfUnsettled(@Param("tripId") Long tripId);

    @Query(value = "SELECT settlement_status FROM trips WHERE id = :tripId FOR UPDATE", nativeQuery = true)
    Optional<String> findSettlementStatusForUpdate(@Param("tripId") Long tripId);

    @Query(value = "SELECT t FROM TripJpaEntity t " +
           "JOIN FETCH t.departureStation " +
           "JOIN FETCH t.arrivalStation " +
           "WHERE t.deletedAt IS NULL " +
           "AND t.operatorId = :operatorId " +
           "AND (:status IS NULL OR t.status = :status) " +
           "AND (:vehicleId IS NULL OR t.vehicleId = :vehicleId) " +
           "ORDER BY t.departureTime DESC",
           countQuery = "SELECT COUNT(t) FROM TripJpaEntity t " +
           "WHERE t.deletedAt IS NULL " +
           "AND t.operatorId = :operatorId " +
           "AND (:status IS NULL OR t.status = :status) " +
           "AND (:vehicleId IS NULL OR t.vehicleId = :vehicleId)")
    org.springframework.data.domain.Page<TripJpaEntity> findByOperatorIdWithFilters(
            @Param("operatorId") Long operatorId,
            @Param("status") com.ticket.catalog.domain.model.TripStatus status,
            @Param("vehicleId") Long vehicleId,
            org.springframework.data.domain.Pageable pageable
    );
}
