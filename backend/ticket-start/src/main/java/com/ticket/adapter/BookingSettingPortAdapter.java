package com.ticket.adapter;

import com.ticket.booking.domain.port.BookingSettingPort;
import com.ticket.partner.application.service.PartnerAdminServiceImpl;
import com.ticket.partner.domain.model.SystemSetting;
import com.ticket.partner.domain.port.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * BE-MED-03: Cross-context adapter wiring SEAT_HOLD_TTL_MINUTES from partner system_settings
 * into context-booking while preserving strict DDD module boundaries.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingSettingPortAdapter implements BookingSettingPort {

    private final SystemSettingRepository systemSettingRepository;

    @Override
    public int getSeatHoldTtlMinutes() {
        return systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SEAT_HOLD_TTL_MINUTES)
                .map(SystemSetting::getSettingValue)
                .map(val -> {
                    if (val == null || val.isBlank()) {
                        return DEFAULT_SEAT_HOLD_TTL_MINUTES;
                    }
                    try {
                        int parsed = Integer.parseInt(val.trim());
                        return parsed > 0 ? parsed : DEFAULT_SEAT_HOLD_TTL_MINUTES;
                    } catch (NumberFormatException ex) {
                        log.warn("Invalid SEAT_HOLD_TTL_MINUTES setting value '{}', falling back to {} minutes",
                                val, DEFAULT_SEAT_HOLD_TTL_MINUTES);
                        return DEFAULT_SEAT_HOLD_TTL_MINUTES;
                    }
                })
                .orElse(DEFAULT_SEAT_HOLD_TTL_MINUTES);
    }
}
