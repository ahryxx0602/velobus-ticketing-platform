package com.ticket.catalog.application.usecase;

import com.ticket.catalog.application.dto.TripDto;

public interface GetTripByIdUseCase {
    TripDto executeGetTrip(Long tripId);
}
