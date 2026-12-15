package com.ticket.partner.presentation;

import com.ticket.partner.application.dto.*;
import com.ticket.partner.application.usecase.PartnerCommandService;
import com.ticket.partner.application.usecase.PartnerQueryService;
import com.ticket.partner.domain.model.OperatorStatus;
import com.ticket.partner.domain.model.VehicleStatus;
import com.ticket.partner.domain.model.VehicleType;
import com.ticket.partner.domain.model.WithdrawalStatus;
import com.ticket.partner.domain.port.PartnerIdentityPort;
import com.ticket.partner.presentation.controller.PartnerController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@DisplayName("Partner Controller Standalone WebMvc Tests")
class PartnerControllerTest {

    @Mock
    private PartnerCommandService commandService;
    @Mock
    private PartnerQueryService queryService;
    @Mock
    private PartnerIdentityPort identityPort;

    @InjectMocks
    private PartnerController controller;

    private MockMvc mockMvc;
    private final Principal mockPrincipal = () -> "10";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        org.mockito.Mockito.lenient().when(identityPort.findUserIdByUsername("10")).thenReturn(Optional.of(10L));
    }

    @Test
    @DisplayName("POST /api/v1/partners/register - Success")
    void testRegisterOperator() throws Exception {
        OperatorResponse resp = OperatorResponse.builder()
                .id(1L)
                .userId(10L)
                .businessName("FUTA Express")
                .brandName("Phuong Trang")
                .status(OperatorStatus.PENDING_APPROVAL)
                .build();
        when(commandService.registerOperator(eq(10L), any(RegisterOperatorCommand.class)))
                .thenReturn(resp);

        String json = """
                {
                    "businessName": "FUTA Express",
                    "brandName": "Phuong Trang",
                    "taxCode": "0301239999",
                    "contactPhone": "19006067",
                    "contactEmail": "hotro@futa.vn"
                }
                """;

        mockMvc.perform(post("/api/v1/partners/register")
                        .principal(mockPrincipal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(1L))
                .andExpect(jsonPath("$.data.status").value("PENDING_APPROVAL"));
    }

    @Test
    @DisplayName("GET /api/v1/partners/vehicles - Returns vehicles list")
    void testGetMyVehicles() throws Exception {
        VehicleResponse v = VehicleResponse.builder()
                .id(100L)
                .plateNumber("51B-123.45")
                .vehicleType(VehicleType.SLEEPER)
                .totalSeats(34)
                .status(VehicleStatus.ACTIVE)
                .build();
        when(queryService.getMyVehicles(10L)).thenReturn(List.of(v));

        mockMvc.perform(get("/api/v1/partners/vehicles").principal(mockPrincipal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].plateNumber").value("51B-123.45"));
    }

    @Test
    @DisplayName("POST /api/v1/partners/wallet/withdraw - Creates withdrawal request")
    void testRequestWithdrawal() throws Exception {
        WithdrawalResponse resp = WithdrawalResponse.builder()
                .id(50L)
                .operatorId(1L)
                .amount(BigDecimal.valueOf(500000))
                .status(WithdrawalStatus.PENDING)
                .build();
        when(commandService.requestWithdrawal(eq(10L), any(WithdrawalCommand.class)))
                .thenReturn(resp);

        String json = """
                {
                    "amount": 500000,
                    "bankName": "Vietcombank",
                    "accountNumber": "0123456789",
                    "accountHolderName": "NGUYEN VAN A"
                }
                """;

        mockMvc.perform(post("/api/v1/partners/wallet/withdraw")
                        .principal(mockPrincipal)
                        .header("Idempotency-Key", "wdr-ctrl-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.amount").value(500000))
                .andExpect(jsonPath("$.data.status").value("PENDING"));
    }

    @Test
    @DisplayName("FIN-001-B: POST /api/v1/partners/wallet/withdraw - Rejects missing Idempotency-Key")
    void testRequestWithdrawalMissingIdempotencyKey() throws Exception {
        String json = """
                {
                    "amount": 500000,
                    "bankName": "Vietcombank",
                    "accountNumber": "0123456789",
                    "accountHolderName": "NGUYEN VAN A"
                }
                """;

        jakarta.servlet.ServletException ex = org.junit.jupiter.api.Assertions.assertThrows(
                jakarta.servlet.ServletException.class,
                () -> mockMvc.perform(post("/api/v1/partners/wallet/withdraw")
                        .principal(mockPrincipal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)));
        com.ticket.shared.exception.BusinessException be =
                (com.ticket.shared.exception.BusinessException) ex.getCause();
        org.junit.jupiter.api.Assertions.assertEquals("IDEMPOTENCY_KEY_REQUIRED", be.getCode());
    }

    @Test
    @DisplayName("FIN-001-B: POST /api/v1/partners/wallet/withdraw - Rejects mismatched header and body Idempotency-Key")
    void testRequestWithdrawalMismatchedIdempotencyKey() throws Exception {
        String json = """
                {
                    "amount": 500000,
                    "bankName": "Vietcombank",
                    "accountNumber": "0123456789",
                    "accountHolderName": "NGUYEN VAN A",
                    "idempotencyKey": "body-key-1"
                }
                """;

        jakarta.servlet.ServletException ex = org.junit.jupiter.api.Assertions.assertThrows(
                jakarta.servlet.ServletException.class,
                () -> mockMvc.perform(post("/api/v1/partners/wallet/withdraw")
                        .principal(mockPrincipal)
                        .header("Idempotency-Key", "header-key-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)));
        com.ticket.shared.exception.BusinessException be =
                (com.ticket.shared.exception.BusinessException) ex.getCause();
        org.junit.jupiter.api.Assertions.assertEquals("IDEMPOTENCY_KEY_MISMATCH", be.getCode());
    }

    @Test
    @DisplayName("FQA-06: GET /api/v1/partners/trips - Returns paginated trips for authenticated operator")
    void testGetMyTripsPaginated() throws Exception {
        PartnerTripResponse trip = PartnerTripResponse.builder()
                .id(999L)
                .tripCode("HN-DN-01")
                .operatorId(1L)
                .vehicleId(5L)
                .departureStationId(1L)
                .arrivalStationId(2L)
                .basePrice(BigDecimal.valueOf(350000))
                .status("SCHEDULED")
                .build();
        com.ticket.shared.dto.PageResponse<PartnerTripResponse> pageResp =
                com.ticket.shared.dto.PageResponse.of(List.of(trip), 0, 10, 1);

        when(queryService.getMyTrips(eq(10L), eq("SCHEDULED"), eq(5L), eq(0), eq(10)))
                .thenReturn(pageResp);

        mockMvc.perform(get("/api/v1/partners/trips")
                        .principal(mockPrincipal)
                        .param("status", "SCHEDULED")
                        .param("vehicleId", "5")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].id").value(999))
                .andExpect(jsonPath("$.data.items[0].tripCode").value("HN-DN-01"))
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    @DisplayName("BE-HIGH-03: POST /api/v1/partners/wallet/withdraw rejects invalid payload with 400 Bad Request")
    void testRequestWithdrawalValidationRejectsInvalidBody() throws Exception {
        String invalidJson = """
                {
                    "amount": -100,
                    "bankName": "",
                    "accountNumber": "",
                    "accountHolderName": ""
                }
                """;

        mockMvc.perform(post("/api/v1/partners/wallet/withdraw")
                        .principal(mockPrincipal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("BE-HIGH-03: POST /api/v1/partners/trips rejects missing required fields with 400 Bad Request")
    void testCreateTripValidationRejectsMissingFields() throws Exception {
        mockMvc.perform(post("/api/v1/partners/trips")
                        .principal(mockPrincipal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripCode\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
