package com.ticket.catalog.infrastructure.persistence.adapter;

import com.ticket.catalog.domain.model.Seat;
import com.ticket.catalog.domain.model.SeatType;
import com.ticket.catalog.domain.model.Station;
import com.ticket.catalog.domain.model.TransportType;
import com.ticket.catalog.domain.model.Trip;
import com.ticket.catalog.domain.model.TripStatus;
import com.ticket.catalog.infrastructure.persistence.entity.StationJpaEntity;
import com.ticket.catalog.infrastructure.persistence.entity.TripJpaEntity;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataSeatRepository;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataStationRepository;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataTripRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ParameterizedPreparedStatementSetter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Phase 1: TripRepositoryImpl JDBC Seat Batching Tests")
class TripRepositoryImplBatchTest {

    @Mock
    private SpringDataTripRepository springDataTripRepository;
    @Mock
    private SpringDataStationRepository springDataStationRepository;
    @Mock
    private SpringDataSeatRepository springDataSeatRepository;
    @Mock
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Uses JdbcTemplate.batchUpdate (batchSize=50) instead of JPA saveAll when JdbcTemplate is present")
    @SuppressWarnings("unchecked")
    void save_withJdbcTemplate_shouldBatchInsertAllSeats() {
        TripRepositoryImpl repo = new TripRepositoryImpl(
                springDataTripRepository, springDataStationRepository, springDataSeatRepository, jdbcTemplate);

        StationJpaEntity dep = new StationJpaEntity();
        dep.setId(1L);
        StationJpaEntity arr = new StationJpaEntity();
        arr.setId(2L);
        when(springDataStationRepository.getReferenceById(1L)).thenReturn(dep);
        when(springDataStationRepository.getReferenceById(2L)).thenReturn(arr);

        when(springDataTripRepository.saveAndFlush(any(TripJpaEntity.class))).thenAnswer(inv -> {
            TripJpaEntity e = inv.getArgument(0);
            e.setId(99L);
            return e;
        });
        when(springDataSeatRepository.existsByTripId(99L)).thenReturn(false);

        List<Seat> seats = IntStream.rangeClosed(1, 45)
                .mapToObj(i -> Seat.builder()
                        .seatNumber(String.format("A%02d", i))
                        .seatType(SeatType.STANDARD)
                        .priceMultiplier(BigDecimal.ONE)
                        .build())
                .toList();

        Trip trip = Trip.builder()
                .tripCode("VB-BATCH-01")
                .departureStation(Station.builder().id(1L).build())
                .arrivalStation(Station.builder().id(2L).build())
                .departureTime(LocalDateTime.now().plusDays(1))
                .arrivalTime(LocalDateTime.now().plusDays(1).plusHours(5))
                .transportType(TransportType.BUS)
                .totalSeats(45)
                .basePrice(BigDecimal.valueOf(250000))
                .status(TripStatus.SCHEDULED)
                .seats(seats)
                .build();

        Trip saved = repo.save(trip);

        assertEquals(99L, saved.getId());
        verify(springDataTripRepository, times(1)).saveAndFlush(any(TripJpaEntity.class));
        verify(jdbcTemplate, times(1)).batchUpdate(
                anyString(),
                eq(seats),
                eq(50),
                any(ParameterizedPreparedStatementSetter.class));
        verify(springDataSeatRepository, never()).saveAll(any(Collection.class));
    }

    @Test
    @DisplayName("Falls back cleanly to JPA saveAll when JdbcTemplate is not injected")
    @SuppressWarnings("unchecked")
    void save_withoutJdbcTemplate_shouldFallbackToJpaSaveAll() {
        TripRepositoryImpl repo = new TripRepositoryImpl(
                springDataTripRepository, springDataStationRepository, springDataSeatRepository);

        when(springDataStationRepository.getReferenceById(1L)).thenReturn(new StationJpaEntity());
        when(springDataStationRepository.getReferenceById(2L)).thenReturn(new StationJpaEntity());
        when(springDataTripRepository.save(any(TripJpaEntity.class))).thenAnswer(inv -> {
            TripJpaEntity e = inv.getArgument(0);
            e.setId(100L);
            return e;
        });
        when(springDataSeatRepository.existsByTripId(100L)).thenReturn(false);

        Trip trip = Trip.builder()
                .tripCode("VB-FALLBACK-01")
                .departureStation(Station.builder().id(1L).build())
                .arrivalStation(Station.builder().id(2L).build())
                .departureTime(LocalDateTime.now().plusDays(1))
                .arrivalTime(LocalDateTime.now().plusDays(1).plusHours(3))
                .transportType(TransportType.BUS)
                .totalSeats(2)
                .basePrice(BigDecimal.valueOf(150000))
                .status(TripStatus.SCHEDULED)
                .seats(List.of(
                        Seat.builder().seatNumber("A01").seatType(SeatType.STANDARD).priceMultiplier(BigDecimal.ONE).build(),
                        Seat.builder().seatNumber("A02").seatType(SeatType.VIP).priceMultiplier(BigDecimal.valueOf(1.2)).build()
                ))
                .build();

        Trip saved = repo.save(trip);

        assertEquals(100L, saved.getId());
        verify(springDataSeatRepository, times(1)).saveAll(any(Collection.class));
    }
}
