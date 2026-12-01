package com.ticket.booking.domain.port;

/**
 * BE-MED-03: Pure domain port allowing context-booking to read dynamic booking settings
 * (such as SEAT_HOLD_TTL_MINUTES) without coupling directly to context-partner.
 */
public interface BookingSettingPort {

    int DEFAULT_SEAT_HOLD_TTL_MINUTES = 10;

    int getSeatHoldTtlMinutes();
}
