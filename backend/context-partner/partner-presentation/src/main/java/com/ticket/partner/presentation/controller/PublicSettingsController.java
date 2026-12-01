package com.ticket.partner.presentation.controller;

import com.ticket.partner.application.usecase.PartnerQueryService;
import com.ticket.shared.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/public/settings")
@RequiredArgsConstructor
public class PublicSettingsController {

    private final PartnerQueryService queryService;

    @GetMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> getPublicSettings() {
        // BE-MED-03: Read dynamic platform settings from system_settings with safe defaults
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("defaultCommissionRate", queryService.getGlobalCommissionRate());
        settings.put("platformName", queryService.getPlatformName());
        settings.put("supportHotline", queryService.getSupportHotline());
        settings.put("seatHoldTtlMinutes", queryService.getSeatHoldTtlMinutes());
        return ResponseEntity.ok(ApiResponse.ok(settings));
    }
}
