package com.ticket.notification.domain.port;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface NotificationBookingPort {
    record BookingDetailsSnapshot(
            Long bookingId,
            String bookingReference,
            Long userId,
            Long tripId,
            String status,
            BigDecimal totalAmount,
            String customerPhone,
            LocalDateTime expiresAt,
            List<String> seatNumbers
    ) {}

    record OperatorTripSnapshot(
            Long tripId,
            Long operatorId,
            String tripCode,
            String departureStationName,
            String arrivalStationName,
            LocalDateTime departureTime,
            int totalSeats,
            int bookedSeats,
            String status
    ) {}

    Optional<BookingDetailsSnapshot> getBookingDetails(String bookingReference);
    Optional<BookingDetailsSnapshot> getBookingDetailsByReferenceAndPhone(String bookingReference, String phone);

    default List<BookingDetailsSnapshot> getBookingsByUserId(Long userId, int limit) {
        return List.of();
    }

    default List<OperatorTripSnapshot> getTripsForOperatorUser(Long userId, int limit) {
        return List.of();
    }

    default List<OperatorTripSnapshot> getAllRecentTrips(int limit) {
        return List.of();
    }

    default Optional<OperatorTripSnapshot> getTripForInspection(Long tripId, Long userId, boolean isAdmin) {
        return Optional.empty();
    }

    default List<BookingDetailsSnapshot> getConfirmedBookingsByTripId(Long tripId, int limit) {
        return List.of();
    }
}
