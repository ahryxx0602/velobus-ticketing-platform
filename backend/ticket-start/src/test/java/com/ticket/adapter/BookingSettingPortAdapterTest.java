package com.ticket.adapter;

import com.ticket.booking.domain.port.BookingSettingPort;
import com.ticket.partner.application.service.PartnerAdminServiceImpl;
import com.ticket.partner.domain.model.SystemSetting;
import com.ticket.partner.domain.port.SystemSettingRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("BookingSettingPortAdapter Unit Tests")
class BookingSettingPortAdapterTest {

    @Mock
    private SystemSettingRepository systemSettingRepository;

    @InjectMocks
    private BookingSettingPortAdapter adapter;

    @Test
    void getSeatHoldTtlMinutes_whenValidSettingPresent_shouldReturnConfiguredMinutes() {
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SEAT_HOLD_TTL_MINUTES))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("20").build()));

        assertThat(adapter.getSeatHoldTtlMinutes()).isEqualTo(20);
    }

    @Test
    void getSeatHoldTtlMinutes_whenMissingOrInvalidOrNonPositive_shouldFallbackToDefault10Minutes() {
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SEAT_HOLD_TTL_MINUTES))
                .thenReturn(Optional.empty());
        assertThat(adapter.getSeatHoldTtlMinutes()).isEqualTo(BookingSettingPort.DEFAULT_SEAT_HOLD_TTL_MINUTES);

        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SEAT_HOLD_TTL_MINUTES))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("not-a-number").build()));
        assertThat(adapter.getSeatHoldTtlMinutes()).isEqualTo(BookingSettingPort.DEFAULT_SEAT_HOLD_TTL_MINUTES);

        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SEAT_HOLD_TTL_MINUTES))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("0").build()));
        assertThat(adapter.getSeatHoldTtlMinutes()).isEqualTo(BookingSettingPort.DEFAULT_SEAT_HOLD_TTL_MINUTES);
    }
}
