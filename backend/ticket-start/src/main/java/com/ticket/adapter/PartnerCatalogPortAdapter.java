package com.ticket.adapter;

import com.ticket.booking.infrastructure.persistence.repository.SpringDataBookingRepository;
import com.ticket.catalog.domain.model.Station;
import com.ticket.catalog.domain.model.TransportType;
import com.ticket.catalog.domain.model.Trip;
import com.ticket.catalog.domain.model.TripStatus;
import com.ticket.catalog.domain.repository.StationRepository;
import com.ticket.catalog.domain.repository.TripRepository;
import com.ticket.catalog.infrastructure.cache.TripRedisCacheService;
import com.ticket.catalog.infrastructure.persistence.entity.TripJpaEntity;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataTripRepository;
import com.ticket.partner.domain.port.PartnerCatalogPort;
import com.ticket.partner.domain.port.UnsettledTripDto;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.exception.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class PartnerCatalogPortAdapter implements PartnerCatalogPort {

    private final SpringDataTripRepository tripRepository;
    private final SpringDataBookingRepository bookingRepository;
    private final TripRepository domainTripRepository;
    private final StationRepository stationRepository;
    private final TripRedisCacheService tripRedisCacheService;

    @Override
    public boolean checkVehicleScheduleOverlap(Long vehicleId, LocalDateTime start, LocalDateTime end, Long excludeTripId) {
        if (vehicleId == null || start == null || end == null) {
            return false;
        }
        return tripRepository.checkVehicleScheduleOverlap(vehicleId, start, end, excludeTripId);
    }

    @Override
    public Optional<Long> findOperatorIdByTripId(Long tripId) {
        if (tripId == null) return Optional.empty();
        return tripRepository.findById(tripId).map(TripJpaEntity::getOperatorId);
    }

    @Override
    @Transactional
    public boolean isTripSettled(Long tripId) {
        if (tripId == null) return false;
        // Current Read (SELECT ... FOR UPDATE) bypasses Hibernate L1 cache and InnoDB REPEATABLE READ snapshot
        // while serializing cleanly with EscrowSettlementScheduler.markTripSettledIfUnsettled (lock order: OperatorWallet -> trips).
        return tripRepository.findSettlementStatusForUpdate(tripId)
                .map("SETTLED"::equalsIgnoreCase)
                .orElse(false);
    }

    @Override
    public List<UnsettledTripDto> findUnsettledTripsBefore(LocalDateTime threshold) {
        return tripRepository.findUnsettledTripsBefore(threshold).stream()
                .map(t -> new UnsettledTripDto(t.getId(), t.getOperatorId(), t.getDepartureTime()))
                .toList();
    }

    @Override
    public List<UnsettledTripDto> findUnsettledTripsBefore(LocalDateTime threshold, int limit) {
        int safeLimit = Math.max(1, limit);
        return tripRepository.findUnsettledTripsBefore(threshold, org.springframework.data.domain.PageRequest.of(0, safeLimit)).stream()
                .map(t -> new UnsettledTripDto(t.getId(), t.getOperatorId(), t.getDepartureTime()))
                .toList();
    }

    @Override
    public List<UnsettledTripDto> findUnsettledTripsBeforeAfterId(LocalDateTime threshold, long afterTripId, int limit) {
        int safeLimit = Math.max(1, limit);
        return tripRepository.findUnsettledTripsBeforeAfterId(
                        threshold, afterTripId, org.springframework.data.domain.PageRequest.of(0, safeLimit)).stream()
                .map(t -> new UnsettledTripDto(t.getId(), t.getOperatorId(), t.getDepartureTime()))
                .toList();
    }

    @Override
    @Transactional
    public void markTripSettled(Long tripId) {
        tripRepository.findById(tripId).ifPresent(t -> {
            t.setSettlementStatus("SETTLED");
            tripRepository.save(t);
        });
    }

    @Override
    @Transactional
    public boolean markTripSettledIfUnsettled(Long tripId) {
        if (tripId == null) return false;
        return tripRepository.markTripSettledIfUnsettled(tripId) > 0;
    }

    @Override
    public BigDecimal getTotalTicketSalesByTripId(Long tripId) {
        if (tripId == null) return BigDecimal.ZERO;
        return bookingRepository.sumConfirmedAmountByTripId(tripId);
    }

    @Override
    @Transactional
    public Long createPartnerTrip(Long operatorId, Long vehicleId, String tripCode,
                                  Long departureStationId, Long arrivalStationId,
                                  LocalDateTime departureTime, LocalDateTime arrivalTime,
                                  BigDecimal basePrice, int seatRows, int seatsPerRow, int vipRows) {
        if (tripCode == null || tripCode.isBlank()) {
            throw new BusinessException("INVALID_TRIP_CODE", "Trip code cannot be blank");
        }
        String normalizedTripCode = tripCode.trim().toUpperCase();
        if (domainTripRepository.existsByTripCode(normalizedTripCode)) {
            throw new BusinessException("TRIP_CODE_EXISTS", "Trip code already exists: " + normalizedTripCode);
        }

        Station departureStation = stationRepository.findById(departureStationId)
                .orElseThrow(() -> new EntityNotFoundException("Station", departureStationId));
        Station arrivalStation = stationRepository.findById(arrivalStationId)
                .orElseThrow(() -> new EntityNotFoundException("Station", arrivalStationId));

        Trip trip = Trip.builder()
                .tripCode(normalizedTripCode)
                .operatorId(operatorId)
                .vehicleId(vehicleId)
                .departureStation(departureStation)
                .arrivalStation(arrivalStation)
                .departureTime(departureTime)
                .arrivalTime(arrivalTime)
                .transportType(TransportType.BUS)
                .basePrice(basePrice)
                .status(TripStatus.SCHEDULED)
                .settlementStatus("UNSETTLED")
                .build();

        trip.validateScheduleAndRoute();
        trip.generateSeatMatrix(seatRows, seatsPerRow, vipRows);

        Trip saved = domainTripRepository.save(trip);
        triggerPostCommitCacheEviction();
        return saved.getId();
    }

    private void triggerPostCommitCacheEviction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    tripRedisCacheService.evictAllSearchCaches();
                }
            });
        } else {
            tripRedisCacheService.evictAllSearchCaches();
        }
    }

    @Override
    public com.ticket.shared.dto.PageResponse<com.ticket.partner.domain.port.PartnerTripDto> findOperatorTrips(Long operatorId, String status, Long vehicleId, int page, int size) {
        if (operatorId == null) {
            return com.ticket.shared.dto.PageResponse.of(java.util.Collections.emptyList(), page, size, 0);
        }
        com.ticket.catalog.domain.model.TripStatus tripStatus = null;
        if (status != null && !status.isBlank()) {
            try {
                tripStatus = com.ticket.catalog.domain.model.TripStatus.valueOf(status.trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new com.ticket.shared.exception.BusinessException(
                        "INVALID_TRIP_STATUS",
                        "Trạng thái chuyến xe không hợp lệ hoặc không được hỗ trợ: " + status
                );
            }
        }

        int validPage = Math.max(0, page);
        int validSize = size <= 0 ? 10 : Math.min(size, 100);
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(validPage, validSize);

        org.springframework.data.domain.Page<TripJpaEntity> resultPage = tripRepository.findByOperatorIdWithFilters(operatorId, tripStatus, vehicleId, pageable);

        List<com.ticket.partner.domain.port.PartnerTripDto> dtoList = resultPage.getContent().stream()
                .map(t -> com.ticket.partner.domain.port.PartnerTripDto.builder()
                        .id(t.getId())
                        .tripCode(t.getTripCode())
                        .operatorId(t.getOperatorId())
                        .vehicleId(t.getVehicleId())
                        .departureStationId(t.getDepartureStation() != null ? t.getDepartureStation().getId() : null)
                        .arrivalStationId(t.getArrivalStation() != null ? t.getArrivalStation().getId() : null)
                        .departureTime(t.getDepartureTime())
                        .arrivalTime(t.getArrivalTime())
                        .basePrice(t.getBasePrice())
                        .status(t.getStatus() != null ? t.getStatus().name() : "SCHEDULED")
                        .build())
                .toList();

        return com.ticket.shared.dto.PageResponse.of(dtoList, validPage, validSize, resultPage.getTotalElements());
    }
}
