package com.ticket.catalog.infrastructure.service;

import com.ticket.catalog.application.dto.CreateStationCommand;
import com.ticket.catalog.application.dto.CreateTripCommand;
import com.ticket.catalog.application.dto.StationDto;
import com.ticket.catalog.application.dto.TripDto;
import com.ticket.catalog.application.usecase.AdminManageCatalogUseCase;
import com.ticket.catalog.application.usecase.CancelTripUseCase;
import com.ticket.catalog.application.usecase.CreateStationUseCase;
import com.ticket.catalog.application.usecase.CreateTripUseCase;
import com.ticket.catalog.domain.model.Station;
import com.ticket.catalog.domain.model.Trip;
import com.ticket.catalog.domain.model.TripStatus;
import com.ticket.catalog.domain.repository.StationRepository;
import com.ticket.catalog.domain.repository.TripRepository;
import com.ticket.catalog.infrastructure.cache.TripRedisCacheService;
import com.ticket.catalog.infrastructure.persistence.entity.StationJpaEntity;
import com.ticket.catalog.infrastructure.persistence.entity.TripJpaEntity;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataStationRepository;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataTripRepository;
import com.ticket.shared.dto.BulkActionResult;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.exception.EntityNotFoundException;
import com.ticket.shared.security.SuperAdminGuard;
import com.ticket.shared.tx.IsolatedTxHelper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminCatalogServiceImpl implements
        CreateStationUseCase,
        CreateTripUseCase,
        CancelTripUseCase,
        AdminManageCatalogUseCase {

    private final StationRepository stationRepository;
    private final TripRepository tripRepository;
    private final TripRedisCacheService cacheService;

    @Autowired(required = false)
    private SpringDataStationRepository springStationRepository;

    @Autowired(required = false)
    private SpringDataTripRepository springTripRepository;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public List<StationDto> getAllStations() {
        return stationRepository.findAll().stream()
                .map(this::toStationDto)
                .toList();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_CREATE", resourceType = "STATION", resourceIdSpel = "#result?.id")
    public StationDto execute(CreateStationCommand command) {
        String normalizedCode = command.getCode().trim().toUpperCase();
        if (stationRepository.existsByCode(normalizedCode)) {
            throw new BusinessException("STATION_CODE_EXISTS", "Station code already exists: " + normalizedCode);
        }

        Station station = Station.builder()
                .code(normalizedCode)
                .name(command.getName().trim())
                .city(command.getCity().trim())
                .latitude(command.getLatitude())
                .longitude(command.getLongitude())
                .build();

        Station saved = stationRepository.save(station);
        triggerPostCommitCacheEviction();
        log.info("[ADMIN CATALOG] Created station: {} ({})", saved.getCode(), saved.getName());
        return toStationDto(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_UPDATE", resourceType = "STATION", resourceIdSpel = "#id")
    public StationDto updateStation(Long id, CreateStationCommand command) {
        Station existing = stationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Station", id));

        String normalizedCode = command.getCode().trim().toUpperCase();
        if (!normalizedCode.equalsIgnoreCase(existing.getCode()) && stationRepository.existsByCode(normalizedCode)) {
            throw new BusinessException("STATION_CODE_EXISTS", "Station code already exists: " + normalizedCode);
        }

        existing.setCode(normalizedCode);
        existing.setName(command.getName().trim());
        existing.setCity(command.getCity().trim());
        existing.setLatitude(command.getLatitude());
        existing.setLongitude(command.getLongitude());

        Station saved = stationRepository.save(existing);
        triggerPostCommitCacheEviction();
        log.info("[ADMIN CATALOG] Updated station id={}: {} ({})", id, saved.getCode(), saved.getName());
        return toStationDto(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_DELETE", resourceType = "STATION", resourceIdSpel = "#id")
    public void deleteStation(Long id) {
        if (springStationRepository != null) {
            StationJpaEntity entity = springStationRepository.findByIdAndDeletedAtIsNull(id)
                    .orElseThrow(() -> new EntityNotFoundException("Station", id));
            long activeTrips = countNative("SELECT COUNT(*) FROM trips WHERE deleted_at IS NULL AND (departure_station_id = ?1 OR arrival_station_id = ?1)", id);
            if (activeTrips > 0) {
                throw new BusinessException("STATION_IN_USE",
                        "Không thể xóa mềm bến xe '" + entity.getName() + "' vì đang có chuyến xe hoạt động tham chiếu.");
            }
            entity.setDeletedAt(LocalDateTime.now());
            entity.setDeletedBy(resolveCurrentActorId());
            springStationRepository.save(entity);
            triggerPostCommitCacheEviction();
            log.info("[ADMIN CATALOG] Soft-deleted station id={} ({})", id, entity.getCode());
            return;
        }
        Station existing = stationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Station", id));
        try {
            stationRepository.deleteById(existing.getId());
            triggerPostCommitCacheEviction();
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("STATION_IN_USE",
                    "Không thể xóa bến xe '" + existing.getName() + "' vì đang được sử dụng bởi các chuyến xe trên hệ thống.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<StationDto> getTrashedStations() {
        if (springStationRepository == null) return List.of();
        return springStationRepository.findAllByDeletedAtIsNotNullOrderByDeletedAtDesc().stream()
                .map(s -> StationDto.builder()
                        .id(s.getId()).code(s.getCode()).name(s.getName()).city(s.getCity())
                        .latitude(s.getLatitude()).longitude(s.getLongitude()).build())
                .toList();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_RESTORE", resourceType = "STATION", resourceIdSpel = "#id")
    public void restoreStation(Long id) {
        if (springStationRepository == null) throw new EntityNotFoundException("Station", id);
        StationJpaEntity entity = springStationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Station", id));
        if (entity.getDeletedAt() == null) return;
        if (stationRepository.existsByCode(entity.getCode())) {
            throw new BusinessException("STATION_CODE_EXISTS", "Mã bến xe '" + entity.getCode() + "' đã tồn tại ở bản ghi đang hoạt động.");
        }
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        springStationRepository.save(entity);
        triggerPostCommitCacheEviction();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_HARD_DELETE", resourceType = "STATION", resourceIdSpel = "#id")
    public void hardDeleteStation(Long id) {
        SuperAdminGuard.requireSuperAdmin();
        if (springStationRepository == null) throw new EntityNotFoundException("Station", id);
        StationJpaEntity entity = springStationRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Station", id));
        if (entity.getDeletedAt() == null) {
            throw new BusinessException("SOFT_DELETE_REQUIRED", "Phải xóa mềm bến xe vào Thùng rác trước khi xóa vĩnh viễn.");
        }
        long tripRefs = countNative("SELECT COUNT(*) FROM trips WHERE departure_station_id = ?1 OR arrival_station_id = ?1", id);
        if (tripRefs > 0) {
            throw new BusinessException("STATION_HAS_TRIPS", "Không thể xóa vĩnh viễn bến xe '" + entity.getCode() + "' vì còn " + tripRefs + " chuyến xe tham chiếu.");
        }
        springStationRepository.delete(entity);
        triggerPostCommitCacheEviction();
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_BULK_CREATE", resourceType = "STATION")
    public BulkActionResult bulkCreateStations(List<CreateStationCommand> commands) {
        BulkActionResult result = new BulkActionResult(commands.size());
        long idx = 0;
        for (CreateStationCommand cmd : commands) {
            idx++;
            try {
                StationDto created = IsolatedTxHelper.runInNewTransaction(transactionManager, () -> execute(cmd));
                result.addSuccess(created.getId());
            } catch (Exception ex) {
                result.addFailure(idx, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_BULK_SOFT_DELETE", resourceType = "STATION")
    public BulkActionResult bulkSoftDeleteStations(List<Long> ids) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> deleteStation(id));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_BULK_RESTORE", resourceType = "STATION")
    public BulkActionResult bulkRestoreStations(List<Long> ids) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> restoreStation(id));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "STATION_BULK_HARD_DELETE", resourceType = "STATION")
    public BulkActionResult bulkHardDeleteStations(List<Long> ids) {
        SuperAdminGuard.requireSuperAdmin();
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> hardDeleteStation(id));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripDto> getAllTrips() {
        return tripRepository.findAll().stream()
                .map(this::toTripDto)
                .toList();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_CREATE", resourceType = "TRIP", resourceIdSpel = "#result?.id")
    public TripDto execute(CreateTripCommand command) {
        String normalizedTripCode = command.getTripCode().trim().toUpperCase();
        if (tripRepository.existsByTripCode(normalizedTripCode)) {
            throw new BusinessException("TRIP_CODE_EXISTS", "Trip code already exists: " + normalizedTripCode);
        }

        Station departureStation = stationRepository.findById(command.getDepartureStationId())
                .orElseThrow(() -> new EntityNotFoundException("Station", command.getDepartureStationId()));
        Station arrivalStation = stationRepository.findById(command.getArrivalStationId())
                .orElseThrow(() -> new EntityNotFoundException("Station", command.getArrivalStationId()));

        Trip trip = Trip.builder()
                .tripCode(normalizedTripCode)
                .departureStation(departureStation)
                .arrivalStation(arrivalStation)
                .departureTime(command.getDepartureTime())
                .arrivalTime(command.getArrivalTime())
                .transportType(command.getTransportType())
                .basePrice(command.getBasePrice())
                .status(TripStatus.SCHEDULED)
                .build();

        trip.validateScheduleAndRoute();
        trip.generateSeatMatrix(command.getTotalRows(), command.getSeatsPerRow(), command.getVipRows());

        Trip saved = tripRepository.save(trip);
        triggerPostCommitCacheEviction();
        log.info("[ADMIN CATALOG] Created trip {} with {} seats ({} VIP rows)",
                saved.getTripCode(), saved.getTotalSeats(), command.getVipRows());

        return toTripDto(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_UPDATE", resourceType = "TRIP", resourceIdSpel = "#id")
    public TripDto updateTrip(Long id, CreateTripCommand command) {
        Trip existing = tripRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Trip", id));

        if (existing.getStatus() == TripStatus.CANCELLED) {
            throw new BusinessException("INVALID_TRIP_STATUS", "Không thể chỉnh sửa chuyến xe đã bị hủy (" + existing.getTripCode() + ")");
        }

        Station departureStation = stationRepository.findById(command.getDepartureStationId())
                .orElseThrow(() -> new EntityNotFoundException("Station", command.getDepartureStationId()));
        Station arrivalStation = stationRepository.findById(command.getArrivalStationId())
                .orElseThrow(() -> new EntityNotFoundException("Station", command.getArrivalStationId()));

        existing.setDepartureStation(departureStation);
        existing.setArrivalStation(arrivalStation);
        existing.setDepartureTime(command.getDepartureTime());
        existing.setArrivalTime(command.getArrivalTime());
        if (command.getTransportType() != null) {
            existing.setTransportType(command.getTransportType());
        }
        if (command.getBasePrice() != null) {
            existing.setBasePrice(command.getBasePrice());
        }
        existing.validateScheduleAndRoute();

        Trip saved = tripRepository.save(existing);
        triggerPostCommitCacheEviction();
        log.info("[ADMIN CATALOG] Updated trip id={} ({})", id, saved.getTripCode());
        return toTripDto(saved);
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_DELETE", resourceType = "TRIP", resourceIdSpel = "#id")
    public void deleteTrip(Long id) {
        if (springTripRepository != null) {
            TripJpaEntity entity = springTripRepository.findByIdAndDeletedAtIsNull(id)
                    .orElseThrow(() -> new EntityNotFoundException("Trip", id));
            if (entity.getStatus() == TripStatus.DEPARTED || !"UNSETTLED".equalsIgnoreCase(entity.getSettlementStatus())) {
                throw new BusinessException("TRIP_LOCKED_FOR_DELETE",
                        "Không thể xóa mềm chuyến '" + entity.getTripCode() + "' vì chuyến đã khởi hành hoặc đã quyết toán.");
            }
            long activeBookings = countNative("SELECT COUNT(*) FROM bookings WHERE trip_id = ?1 AND status IN ('PENDING','HELD','CONFIRMED')", id);
            if (activeBookings > 0) {
                throw new BusinessException("TRIP_HAS_BOOKINGS",
                        "Chuyến xe '" + entity.getTripCode() + "' đang có đơn đặt vé hoặc giữ chỗ. Vui lòng sử dụng chức năng 'Hủy chuyến'.");
            }
            entity.setDeletedAt(LocalDateTime.now());
            entity.setDeletedBy(resolveCurrentActorId());
            springTripRepository.save(entity);
            triggerPostCommitCacheEviction();
            log.info("[ADMIN CATALOG] Soft-deleted trip id={} ({})", id, entity.getTripCode());
            return;
        }
        Trip existing = tripRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Trip", id));
        try {
            tripRepository.deleteById(existing.getId());
            triggerPostCommitCacheEviction();
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("TRIP_HAS_BOOKINGS",
                    "Chuyến xe '" + existing.getTripCode() + "' đã có đơn đặt vé. Vui lòng sử dụng chức năng 'Hủy chuyến' thay vì xóa cứng.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripDto> getTrashedTrips() {
        if (springTripRepository == null) return List.of();
        return springTripRepository.findAllByDeletedAtIsNotNullOrderByDeletedAtDesc().stream()
                .map(t -> TripDto.builder()
                        .id(t.getId()).tripCode(t.getTripCode())
                        .departureStationCode(t.getDepartureStation().getCode())
                        .departureStationName(t.getDepartureStation().getName())
                        .arrivalStationCode(t.getArrivalStation().getCode())
                        .arrivalStationName(t.getArrivalStation().getName())
                        .departureTime(t.getDepartureTime()).arrivalTime(t.getArrivalTime())
                        .transportType(t.getTransportType().name())
                        .basePrice(t.getBasePrice()).totalSeats(t.getTotalSeats())
                        .status(t.getStatus() != null ? t.getStatus().name() : "SCHEDULED")
                        .build())
                .toList();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_RESTORE", resourceType = "TRIP", resourceIdSpel = "#id")
    public void restoreTrip(Long id) {
        if (springTripRepository == null) throw new EntityNotFoundException("Trip", id);
        TripJpaEntity entity = springTripRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Trip", id));
        if (entity.getDeletedAt() == null) return;
        if (tripRepository.existsByTripCode(entity.getTripCode())) {
            throw new BusinessException("TRIP_CODE_EXISTS", "Mã chuyến '" + entity.getTripCode() + "' đã tồn tại ở chuyến đang hoạt động.");
        }
        if (entity.getDepartureStation() == null || entity.getDepartureStation().getDeletedAt() != null
                || entity.getArrivalStation() == null || entity.getArrivalStation().getDeletedAt() != null) {
            throw new BusinessException("STATION_DELETED", "Bến đi hoặc bến đến của chuyến xe đã bị xóa mềm. Vui lòng khôi phục bến xe trước.");
        }
        if (entity.getOperatorId() != null) {
            long activeOp = countNative("SELECT COUNT(*) FROM bus_operators WHERE id = ?1 AND deleted_at IS NULL AND status = 'ACTIVE'", entity.getOperatorId());
            if (activeOp == 0) {
                throw new BusinessException("OPERATOR_INACTIVE_OR_DELETED", "Nhà xe sở hữu chuyến không còn hoạt động hoặc đã bị xóa mềm.");
            }
        }
        if (entity.getVehicleId() != null) {
            long activeVeh = countNative("SELECT COUNT(*) FROM vehicles WHERE id = ?1 AND deleted_at IS NULL", entity.getVehicleId());
            if (activeVeh == 0) {
                throw new BusinessException("VEHICLE_DELETED", "Phương tiện gắn với chuyến đã bị xóa mềm.");
            }
            if (entity.getDepartureTime() != null && entity.getArrivalTime() != null
                    && springTripRepository.checkVehicleScheduleOverlap(
                            entity.getVehicleId(),
                            entity.getDepartureTime().minusMinutes(30),
                            entity.getArrivalTime().plusMinutes(30),
                            entity.getId())) {
                throw new BusinessException("SCHEDULE_OVERLAP", "Xe của chuyến này đã được xếp lịch chạy trùng giờ (kèm đệm 30 phút).");
            }
        }
        entity.setDeletedAt(null);
        entity.setDeletedBy(null);
        springTripRepository.save(entity);
        triggerPostCommitCacheEviction();
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_HARD_DELETE", resourceType = "TRIP", resourceIdSpel = "#id")
    public void hardDeleteTrip(Long id) {
        SuperAdminGuard.requireSuperAdmin();
        if (springTripRepository == null) throw new EntityNotFoundException("Trip", id);
        TripJpaEntity entity = springTripRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Trip", id));
        if (entity.getDeletedAt() == null) {
            throw new BusinessException("SOFT_DELETE_REQUIRED", "Phải xóa mềm chuyến xe vào Thùng rác trước khi xóa vĩnh viễn.");
        }
        long bookingRefs = countNative("SELECT COUNT(*) FROM bookings WHERE trip_id = ?1", id);
        long walletRefs = countNative("SELECT COUNT(*) FROM wallet_transactions WHERE trip_id = ?1", id);
        if (bookingRefs > 0 || walletRefs > 0 || !"UNSETTLED".equalsIgnoreCase(entity.getSettlementStatus())) {
            throw new BusinessException("TRIP_LEDGER_PROTECTED",
                    "Không thể xóa vĩnh viễn chuyến '" + entity.getTripCode() + "' vì có dữ liệu đơn vé hoặc giao dịch ví liên quan.");
        }
        if (entityManager != null) {
            entityManager.createNativeQuery("DELETE FROM seats WHERE trip_id = ?1").setParameter(1, id).executeUpdate();
        }
        springTripRepository.delete(entity);
        triggerPostCommitCacheEviction();
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_BULK_CREATE", resourceType = "TRIP")
    public BulkActionResult bulkCreateTrips(List<CreateTripCommand> commands) {
        BulkActionResult result = new BulkActionResult(commands.size());
        long idx = 0;
        for (CreateTripCommand cmd : commands) {
            idx++;
            try {
                TripDto created = IsolatedTxHelper.runInNewTransaction(transactionManager, () -> execute(cmd));
                result.addSuccess(created.getId());
            } catch (Exception ex) {
                result.addFailure(idx, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_BULK_SOFT_DELETE", resourceType = "TRIP")
    public BulkActionResult bulkSoftDeleteTrips(List<Long> ids) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> deleteTrip(id));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_BULK_RESTORE", resourceType = "TRIP")
    public BulkActionResult bulkRestoreTrips(List<Long> ids) {
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> restoreTrip(id));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    @Override
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_BULK_HARD_DELETE", resourceType = "TRIP")
    public BulkActionResult bulkHardDeleteTrips(List<Long> ids) {
        SuperAdminGuard.requireSuperAdmin();
        List<Long> uniqueIds = IsolatedTxHelper.uniqueIds(ids);
        BulkActionResult result = new BulkActionResult(uniqueIds.size());
        for (Long id : uniqueIds) {
            try {
                IsolatedTxHelper.runInNewTransaction(transactionManager, () -> hardDeleteTrip(id));
                result.addSuccess(id);
            } catch (Exception ex) {
                result.addFailure(id, ex.getMessage());
            }
        }
        return result;
    }

    private Long resolveCurrentActorId() {
        if (entityManager == null) return null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || auth.getName().isBlank()) return null;
        try {
            Object res = entityManager.createNativeQuery("SELECT id FROM users WHERE username = ?1 LIMIT 1")
                    .setParameter(1, auth.getName())
                    .getResultList().stream().findFirst().orElse(null);
            return res instanceof Number n ? n.longValue() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private long countNative(String sql, Long id) {
        if (entityManager == null) return 0L;
        Object single = entityManager.createNativeQuery(sql).setParameter(1, id).getSingleResult();
        return single instanceof Number n ? n.longValue() : 0L;
    }

    @Override
    @Transactional
    @com.ticket.shared.annotation.AdminAuditable(action = "TRIP_CANCEL", resourceType = "TRIP", resourceIdSpel = "#tripId")
    public TripDto execute(Long tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new EntityNotFoundException("Trip", tripId));

        trip.cancel();
        Trip saved = tripRepository.save(trip);
        triggerPostCommitCacheEviction();
        log.info("[ADMIN CATALOG] Cancelled trip {} (id={})", saved.getTripCode(), saved.getId());

        return toTripDto(saved);
    }

    private void triggerPostCommitCacheEviction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cacheService.evictAllSearchCaches();
                }
            });
        } else {
            cacheService.evictAllSearchCaches();
        }
    }

    private StationDto toStationDto(Station s) {
        return StationDto.builder()
                .id(s.getId())
                .code(s.getCode())
                .name(s.getName())
                .city(s.getCity())
                .latitude(s.getLatitude())
                .longitude(s.getLongitude())
                .build();
    }

    private TripDto toTripDto(Trip t) {
        return TripDto.builder()
                .id(t.getId())
                .tripCode(t.getTripCode())
                .departureStationCode(t.getDepartureStation().getCode())
                .departureStationName(t.getDepartureStation().getName())
                .departureCity(t.getDepartureStation().getCity())
                .departureLatitude(t.getDepartureStation().getLatitude())
                .departureLongitude(t.getDepartureStation().getLongitude())
                .arrivalStationCode(t.getArrivalStation().getCode())
                .arrivalStationName(t.getArrivalStation().getName())
                .arrivalCity(t.getArrivalStation().getCity())
                .arrivalLatitude(t.getArrivalStation().getLatitude())
                .arrivalLongitude(t.getArrivalStation().getLongitude())
                .departureTime(t.getDepartureTime())
                .arrivalTime(t.getArrivalTime())
                .transportType(t.getTransportType().name())
                .basePrice(t.getBasePrice())
                .totalSeats(t.getTotalSeats())
                .status(t.getStatus() != null ? t.getStatus().name() : "SCHEDULED")
                .build();
    }
}
