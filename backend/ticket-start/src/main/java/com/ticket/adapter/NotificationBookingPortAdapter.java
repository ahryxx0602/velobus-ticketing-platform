package com.ticket.adapter;

import com.ticket.booking.domain.model.Booking;
import com.ticket.booking.domain.model.BookingStatus;
import com.ticket.booking.domain.repository.BookingRepository;
import com.ticket.catalog.infrastructure.persistence.entity.TripJpaEntity;
import com.ticket.catalog.infrastructure.persistence.repository.SpringDataTripRepository;
import com.ticket.identity.domain.repository.UserRepository;
import com.ticket.notification.domain.port.NotificationBookingPort;
import com.ticket.partner.domain.port.BusOperatorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class NotificationBookingPortAdapter implements NotificationBookingPort {

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final SpringDataTripRepository tripRepository;
    private final BusOperatorRepository busOperatorRepository;

    @Override
    public Optional<BookingDetailsSnapshot> getBookingDetails(String bookingReference) {
        if (bookingReference == null || bookingReference.isBlank()) {
            return Optional.empty();
        }
        return bookingRepository.findByReference(bookingReference).map(this::toSnapshot);
    }

    @Override
    public Optional<BookingDetailsSnapshot> getBookingDetailsByReferenceAndPhone(String bookingReference, String phone) {
        if (bookingReference == null || bookingReference.isBlank() || phone == null || phone.isBlank()) {
            return Optional.empty();
        }
        String normalizedPhone = phone.trim();
        return bookingRepository.findByReference(bookingReference)
                .filter(b -> {
                    if (b.getPhone() != null && !b.getPhone().isBlank()) {
                        return normalizedPhone.equals(b.getPhone().trim());
                    }
                    if (b.getUserId() != null) {
                        return userRepository.findById(b.getUserId())
                                .map(u -> normalizedPhone.equals(u.getPhone()))
                                .orElse(false);
                    }
                    return false;
                })
                .map(this::toSnapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingDetailsSnapshot> getBookingsByUserId(Long userId, int limit) {
        if (userId == null || limit <= 0) {
            return List.of();
        }
        return bookingRepository.findByUserId(userId, 0, limit).getItems()
                .stream()
                .map(this::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OperatorTripSnapshot> getTripsForOperatorUser(Long userId, int limit) {
        if (userId == null || limit <= 0) {
            return List.of();
        }
        return busOperatorRepository.findByUserId(userId)
                .map(operator -> tripRepository.findByOperatorIdWithFilters(
                                operator.getId(), null, null, PageRequest.of(0, limit))
                        .getContent()
                        .stream()
                        .map(this::toTripSnapshot)
                        .toList())
                .orElse(List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OperatorTripSnapshot> getAllRecentTrips(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        return tripRepository.findAllWithStations().stream()
                .limit(limit)
                .map(this::toTripSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OperatorTripSnapshot> getTripForInspection(Long tripId, Long userId, boolean isAdmin) {
        if (tripId == null || userId == null) {
            return Optional.empty();
        }
        Optional<TripJpaEntity> tripOpt = tripRepository.findByIdWithStations(tripId);
        if (tripOpt.isEmpty()) {
            return Optional.empty();
        }
        TripJpaEntity trip = tripOpt.get();
        if (!isAdmin) {
            Long operatorId = busOperatorRepository.findByUserId(userId)
                    .map(op -> op.getId())
                    .orElse(null);
            if (operatorId == null || !operatorId.equals(trip.getOperatorId())) {
                return Optional.empty();
            }
        }
        return Optional.of(toTripSnapshot(trip));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingDetailsSnapshot> getConfirmedBookingsByTripId(Long tripId, int limit) {
        if (tripId == null || limit <= 0) {
            return List.of();
        }
        return bookingRepository.findAllWithFilters(BookingStatus.CONFIRMED, tripId, null, 0, limit)
                .getItems()
                .stream()
                .map(this::toSnapshot)
                .toList();
    }

    private OperatorTripSnapshot toTripSnapshot(TripJpaEntity trip) {
        int bookedSeats = bookingRepository.findConfirmedSeatNumbers(trip.getId()).size();
        String depName = trip.getDepartureStation() != null ? trip.getDepartureStation().getName() : "N/A";
        String arrName = trip.getArrivalStation() != null ? trip.getArrivalStation().getName() : "N/A";
        return new OperatorTripSnapshot(
                trip.getId(),
                trip.getOperatorId(),
                trip.getTripCode(),
                depName,
                arrName,
                trip.getDepartureTime(),
                trip.getTotalSeats() != null ? trip.getTotalSeats() : 0,
                bookedSeats,
                trip.getStatus() != null ? trip.getStatus().name() : "UNKNOWN"
        );
    }

    private BookingDetailsSnapshot toSnapshot(Booking b) {
        return new BookingDetailsSnapshot(
                b.getId(),
                b.getBookingReference(),
                b.getUserId(),
                b.getTripId(),
                b.getStatus() != null ? b.getStatus().name() : null,
                b.getTotalAmount(),
                b.getPhone(),
                b.getExpiresAt(),
                b.getSeatNumbers()
        );
    }
}
