package com.ticket.partner.presentation;

import com.ticket.partner.application.usecase.PartnerQueryService;
import com.ticket.partner.presentation.controller.PublicSettingsController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@DisplayName("PublicSettingsController Unit Tests")
class PublicSettingsControllerTest {

    @Mock
    private PartnerQueryService queryService;

    @InjectMocks
    private PublicSettingsController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    @DisplayName("BE-MED-03: GET /api/v1/public/settings returns dynamic settings from PartnerQueryService")
    void getPublicSettings_ShouldReturnDynamicSettings() throws Exception {
        when(queryService.getGlobalCommissionRate()).thenReturn(BigDecimal.valueOf(12.5));
        when(queryService.getPlatformName()).thenReturn("VeloBus Pro");
        when(queryService.getSupportHotline()).thenReturn("1900-8888");
        when(queryService.getSeatHoldTtlMinutes()).thenReturn(15);

        mockMvc.perform(get("/api/v1/public/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.defaultCommissionRate").value(12.5))
                .andExpect(jsonPath("$.data.platformName").value("VeloBus Pro"))
                .andExpect(jsonPath("$.data.supportHotline").value("1900-8888"))
                .andExpect(jsonPath("$.data.seatHoldTtlMinutes").value(15));
    }
}
