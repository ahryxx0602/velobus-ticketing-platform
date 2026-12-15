package com.ticket.partner.application;

import com.ticket.partner.application.dto.*;
import com.ticket.partner.application.listener.PartnerPaymentEventListener;
import com.ticket.partner.application.service.PartnerAdminServiceImpl;
import com.ticket.partner.application.service.PartnerCommandServiceImpl;
import com.ticket.partner.application.service.PartnerQueryServiceImpl;
import com.ticket.partner.domain.model.*;
import com.ticket.partner.domain.port.*;
import com.ticket.shared.event.BookingRefundedEvent;
import com.ticket.shared.event.PaymentConfirmedEvent;
import com.ticket.shared.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Partner Application Layer Unit Tests")
class PartnerApplicationTest {

    @Mock
    private BusOperatorRepository operatorRepository;
    @Mock
    private VehicleRepository vehicleRepository;
    @Mock
    private DriverRepository driverRepository;
    @Mock
    private OperatorWalletRepository walletRepository;
    @Mock
    private WalletTransactionRepository transactionRepository;
    @Mock
    private WithdrawalRequestRepository withdrawalRepository;
    @Mock
    private BannerRepository bannerRepository;
    @Mock
    private SystemSettingRepository systemSettingRepository;
    @Mock
    private PartnerCatalogPort partnerCatalogPort;
    @Mock
    private PartnerIdentityPort partnerIdentityPort;

    private PartnerCommandServiceImpl commandService;
    private PartnerAdminServiceImpl adminService;
    private PartnerQueryServiceImpl queryService;
    private PartnerPaymentEventListener paymentEventListener;

    @BeforeEach
    void setUp() {
        commandService = new PartnerCommandServiceImpl(
                operatorRepository, vehicleRepository, driverRepository,
                walletRepository, transactionRepository, withdrawalRepository, bannerRepository,
                partnerCatalogPort, systemSettingRepository
        );
        adminService = new PartnerAdminServiceImpl(
                operatorRepository, walletRepository, transactionRepository,
                withdrawalRepository, bannerRepository, systemSettingRepository, partnerIdentityPort
        );
        queryService = new PartnerQueryServiceImpl(
                operatorRepository, vehicleRepository, driverRepository,
                walletRepository, transactionRepository, withdrawalRepository, bannerRepository, systemSettingRepository,
                partnerCatalogPort
        );
        paymentEventListener = new PartnerPaymentEventListener(
                partnerCatalogPort, queryService, walletRepository, transactionRepository
        );
    }

    @Test
    @DisplayName("Register Operator - Success creates operator and empty wallet")
    void testRegisterOperatorSuccess() {
        RegisterOperatorCommand cmd = RegisterOperatorCommand.builder()
                .businessName("FUTA Express Co")
                .brandName("Phuong Trang")
                .taxCode("0301239999")
                .contactPhone("19006067")
                .contactEmail("contact@futa.vn")
                .build();

        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.empty());
        when(operatorRepository.existsByTaxCode("0301239999")).thenReturn(false);

        BusOperator saved = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .businessName(cmd.getBusinessName())
                .brandName(cmd.getBrandName())
                .taxCode(cmd.getTaxCode())
                .status(OperatorStatus.PENDING_APPROVAL)
                .build();
        when(operatorRepository.save(any(BusOperator.class))).thenReturn(saved);

        OperatorResponse response = commandService.registerOperator(10L, cmd);

        assertNotNull(response);
        assertEquals(1L, response.getId());
        assertEquals(OperatorStatus.PENDING_APPROVAL, response.getStatus());

        verify(walletRepository, times(1)).save(any(OperatorWallet.class));
    }

    @Test
    @DisplayName("Register Operator - Fails when duplicate tax code")
    void testRegisterOperatorDuplicateTaxCode() {
        RegisterOperatorCommand cmd = RegisterOperatorCommand.builder()
                .taxCode("0301239999")
                .build();

        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.empty());
        when(operatorRepository.existsByTaxCode("0301239999")).thenReturn(true);

        assertThrows(BusinessException.class, () -> commandService.registerOperator(10L, cmd));
    }

    @Test
    @DisplayName("Vehicle - TenantStatusGuard blocks unapproved operators")
    void testCreateVehicleBlocksPendingOperator() {
        BusOperator pendingOp = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .status(OperatorStatus.PENDING_APPROVAL)
                .build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(pendingOp));

        VehicleCommand cmd = VehicleCommand.builder()
                .plateNumber("51B-123.45")
                .totalSeats(34)
                .build();

        assertThrows(BusinessException.class, () -> commandService.createVehicle(10L, cmd));
    }

    @Test
    @DisplayName("Withdrawal - Locks available balance into locked balance")
    void testRequestWithdrawalLocksBalance() {
        BusOperator activeOp = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .status(OperatorStatus.ACTIVE)
                .build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(activeOp));

        OperatorWallet wallet = OperatorWallet.builder()
                .id(100L)
                .operatorId(1L)
                .availableBalance(BigDecimal.valueOf(1000000))
                .lockedBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();
        when(walletRepository.findByOperatorIdForUpdate(1L)).thenReturn(Optional.of(wallet));

        WithdrawalCommand cmd = WithdrawalCommand.builder()
                .amount(BigDecimal.valueOf(400000))
                .bankName("Vietcombank")
                .accountNumber("123456789")
                .accountHolderName("NGUYEN VAN A")
                .idempotencyKey("wdr-init-1")
                .build();

        WithdrawalRequest savedReq = WithdrawalRequest.builder()
                .id(50L)
                .operatorId(1L)
                .amount(cmd.getAmount())
                .status(WithdrawalStatus.PENDING)
                .build();
        when(withdrawalRepository.save(any(WithdrawalRequest.class))).thenReturn(savedReq);

        WithdrawalResponse resp = commandService.requestWithdrawal(10L, cmd);

        assertNotNull(resp);
        assertEquals(BigDecimal.valueOf(600000), wallet.getAvailableBalance());
        assertEquals(BigDecimal.valueOf(400000), wallet.getLockedBalance());
        verify(transactionRepository, times(1)).save(any(WalletTransaction.class));
    }

    @Test
    @DisplayName("FIN-001: Withdrawal - Idempotent replay with same key and payload returns existing request without re-locking")
    void testRequestWithdrawalIdempotencyReplay() {
        BusOperator activeOp = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .status(OperatorStatus.ACTIVE)
                .build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(activeOp));

        OperatorWallet wallet = OperatorWallet.builder()
                .id(100L)
                .operatorId(1L)
                .availableBalance(BigDecimal.valueOf(600000))
                .lockedBalance(BigDecimal.valueOf(400000))
                .debtBalance(BigDecimal.ZERO)
                .build();
        when(walletRepository.findByOperatorIdForUpdate(1L)).thenReturn(Optional.of(wallet));

        WithdrawalRequest existing = WithdrawalRequest.builder()
                .id(55L)
                .operatorId(1L)
                .amount(BigDecimal.valueOf(400000))
                .bankName("Vietcombank")
                .accountNumber("123456789")
                .accountHolderName("NGUYEN VAN A")
                .idempotencyKey("wdr-key-123")
                .status(WithdrawalStatus.PENDING)
                .build();
        when(withdrawalRepository.findByOperatorIdAndIdempotencyKey(1L, "wdr-key-123"))
                .thenReturn(Optional.of(existing));

        WithdrawalCommand cmd = WithdrawalCommand.builder()
                .amount(BigDecimal.valueOf(400000))
                .bankName("Vietcombank")
                .accountNumber("123456789")
                .accountHolderName("NGUYEN VAN A")
                .idempotencyKey("wdr-key-123")
                .build();

        WithdrawalResponse resp = commandService.requestWithdrawal(10L, cmd);

        assertEquals(55L, resp.getId());
        assertEquals("wdr-key-123", resp.getIdempotencyKey());
        assertEquals(BigDecimal.valueOf(600000), wallet.getAvailableBalance());
        verify(withdrawalRepository, never()).save(any());
        verify(walletRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("FIN-001: Withdrawal - Same idempotency key with different payload throws IDEMPOTENCY_KEY_PAYLOAD_MISMATCH")
    void testRequestWithdrawalIdempotencyPayloadMismatch() {
        BusOperator activeOp = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .status(OperatorStatus.ACTIVE)
                .build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(activeOp));

        OperatorWallet wallet = OperatorWallet.builder()
                .id(100L)
                .operatorId(1L)
                .availableBalance(BigDecimal.valueOf(600000))
                .lockedBalance(BigDecimal.valueOf(400000))
                .debtBalance(BigDecimal.ZERO)
                .build();
        when(walletRepository.findByOperatorIdForUpdate(1L)).thenReturn(Optional.of(wallet));

        WithdrawalRequest existing = WithdrawalRequest.builder()
                .id(55L)
                .operatorId(1L)
                .amount(BigDecimal.valueOf(400000))
                .bankName("Vietcombank")
                .accountNumber("123456789")
                .accountHolderName("NGUYEN VAN A")
                .idempotencyKey("wdr-key-123")
                .status(WithdrawalStatus.PENDING)
                .build();
        when(withdrawalRepository.findByOperatorIdAndIdempotencyKey(1L, "wdr-key-123"))
                .thenReturn(Optional.of(existing));

        WithdrawalCommand cmd = WithdrawalCommand.builder()
                .amount(BigDecimal.valueOf(500000))
                .bankName("Vietcombank")
                .accountNumber("123456789")
                .accountHolderName("NGUYEN VAN A")
                .idempotencyKey("wdr-key-123")
                .build();

        BusinessException ex = assertThrows(BusinessException.class, () -> commandService.requestWithdrawal(10L, cmd));
        assertEquals("IDEMPOTENCY_KEY_PAYLOAD_MISMATCH", ex.getCode());
    }

    @Test
    @DisplayName("FIN-001-B: Withdrawal - Missing idempotency key throws IDEMPOTENCY_KEY_REQUIRED")
    void testRequestWithdrawalRequiresIdempotencyKey() {
        BusOperator activeOp = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .status(OperatorStatus.ACTIVE)
                .build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(activeOp));

        WithdrawalCommand cmd = WithdrawalCommand.builder()
                .amount(BigDecimal.valueOf(400000))
                .bankName("Vietcombank")
                .accountNumber("123456789")
                .accountHolderName("NGUYEN VAN A")
                .build();

        BusinessException ex = assertThrows(BusinessException.class, () -> commandService.requestWithdrawal(10L, cmd));
        assertEquals("IDEMPOTENCY_KEY_REQUIRED", ex.getCode());
        verify(walletRepository, never()).findByOperatorIdForUpdate(any());
    }

    @Test
    @DisplayName("Admin - Approve Operator grants ROLE_OPERATOR")
    void testAdminApproveOperator() {
        BusOperator operator = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .status(OperatorStatus.PENDING_APPROVAL)
                .build();
        when(operatorRepository.findById(1L)).thenReturn(Optional.of(operator));
        when(operatorRepository.save(any(BusOperator.class))).thenAnswer(i -> i.getArgument(0));

        OperatorResponse resp = adminService.approveOperator(1L, 99L);

        assertEquals(OperatorStatus.ACTIVE, resp.getStatus());
        verify(partnerIdentityPort, times(1)).grantOperatorRole(10L);
    }

    @Test
    @DisplayName("2-Tier Commission - Overrides with custom rate when present")
    void test2TierCommissionResolution() {
        // Case 1: Operator có custom rate 7%
        BusOperator customOp = BusOperator.builder()
                .id(1L)
                .commissionRate(BigDecimal.valueOf(7.0))
                .build();
        when(operatorRepository.findById(1L)).thenReturn(Optional.of(customOp));

        BigDecimal rate1 = queryService.getEffectiveCommissionRate(1L);
        assertEquals(BigDecimal.valueOf(7.0), rate1);

        // Case 2: Operator không có custom rate -> Fallback global rate 12%
        BusOperator defaultOp = BusOperator.builder()
                .id(2L)
                .commissionRate(null)
                .build();
        when(operatorRepository.findById(2L)).thenReturn(Optional.of(defaultOp));
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_COMMISSION_DEFAULT))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("12.0").build()));

        BigDecimal rate2 = queryService.getEffectiveCommissionRate(2L);
        assertEquals(BigDecimal.valueOf(12.0), rate2);
    }

    @Test
    @DisplayName("EventListener - PaymentConfirmed credits escrow pending atomic")
    void testPaymentConfirmedCreditsEscrow() {
        Long tripId = 200L;
        Long operatorId = 1L;
        BigDecimal ticketPrice = BigDecimal.valueOf(1000000); // 1,000,000 VND

        when(partnerCatalogPort.findOperatorIdByTripId(tripId)).thenReturn(Optional.of(operatorId));

        BusOperator op = BusOperator.builder()
                .id(operatorId)
                .commissionRate(BigDecimal.valueOf(10.0)) // 10%
                .build();
        when(operatorRepository.findById(operatorId)).thenReturn(Optional.of(op));

        OperatorWallet wallet = OperatorWallet.builder()
                .id(10L)
                .operatorId(operatorId)
                .availableBalance(BigDecimal.ZERO)
                .build();
        when(walletRepository.findByOperatorId(operatorId)).thenReturn(Optional.of(wallet));

        PaymentConfirmedEvent event = new PaymentConfirmedEvent(
                "evt-1", "PAY-1", "BKG-1", 101L, 5L, tripId,
                "customer@test.com", "0901234567", "Nguyen Van A",
                ticketPrice, List.of("A01"), Instant.now()
        );

        paymentEventListener.onPaymentConfirmed(event);

        // Net = 1,000,000 - 10% = 900,000 VND
        verify(walletRepository, times(1)).creditPendingAtomic(operatorId, BigDecimal.valueOf(900000));
        verify(transactionRepository, times(1)).save(any(WalletTransaction.class));
    }

    @Test
    @DisplayName("Trip Scheduling - Prevents schedule overlap with 30m buffer")
    void testCreateTripWithScheduleOverlapCheck() {
        BusOperator op = BusOperator.builder()
                .id(1L)
                .userId(10L)
                .status(OperatorStatus.ACTIVE)
                .build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(op));

        Vehicle v = Vehicle.builder()
                .id(5L)
                .operatorId(1L)
                .plateNumber("51B-123.45")
                .totalSeats(34)
                .status(VehicleStatus.ACTIVE)
                .build();
        when(vehicleRepository.findByIdAndOperatorId(5L, 1L)).thenReturn(Optional.of(v));

        LocalDateTime dep = LocalDateTime.now().plusDays(1);
        LocalDateTime arr = dep.plusHours(4);

        CreatePartnerTripCommand cmd = CreatePartnerTripCommand.builder()
                .tripCode("FUTA-SGN-DL")
                .vehicleId(5L)
                .departureStationId(1L)
                .arrivalStationId(2L)
                .departureTime(dep)
                .arrivalTime(arr)
                .basePrice(BigDecimal.valueOf(250000))
                .build();

        // Case 1: Overlap detected -> Throws BusinessException
        when(partnerCatalogPort.checkVehicleScheduleOverlap(eq(5L), any(), any(), isNull()))
                .thenReturn(true);

        assertThrows(BusinessException.class, () -> commandService.createTrip(10L, cmd));

        // Case 2: No overlap -> Success creates trip passing Vehicle seat matrix (10x4, 2 VIP rows)
        when(partnerCatalogPort.checkVehicleScheduleOverlap(eq(5L), any(), any(), isNull()))
                .thenReturn(false);
        when(partnerCatalogPort.createPartnerTrip(eq(1L), eq(5L), eq("FUTA-SGN-DL"), eq(1L), eq(2L), eq(dep), eq(arr), eq(BigDecimal.valueOf(250000)), eq(10), eq(4), eq(2)))
                .thenReturn(999L);

        PartnerTripResponse resp = commandService.createTrip(10L, cmd);
        assertNotNull(resp);
        assertEquals(999L, resp.getId());
        assertEquals("FUTA-SGN-DL", resp.getTripCode());
    }

    @Test
    @DisplayName("BE-HIGH-03: createTrip rejects blank tripCode, identical stations, and non-positive basePrice")
    void testCreateTripValidationGuards() {
        BusOperator op = BusOperator.builder().id(1L).userId(10L).status(OperatorStatus.ACTIVE).build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(op));

        LocalDateTime dep = LocalDateTime.now().plusDays(1);
        LocalDateTime arr = dep.plusHours(4);

        // Blank tripCode
        CreatePartnerTripCommand blankCode = CreatePartnerTripCommand.builder()
                .tripCode("   ").vehicleId(5L).departureStationId(1L).arrivalStationId(2L)
                .departureTime(dep).arrivalTime(arr).basePrice(BigDecimal.valueOf(200000)).build();
        BusinessException ex1 = assertThrows(BusinessException.class, () -> commandService.createTrip(10L, blankCode));
        assertEquals("INVALID_TRIP_CODE", ex1.getCode());

        // Same departure and arrival station
        CreatePartnerTripCommand sameStation = CreatePartnerTripCommand.builder()
                .tripCode("TRIP-1").vehicleId(5L).departureStationId(1L).arrivalStationId(1L)
                .departureTime(dep).arrivalTime(arr).basePrice(BigDecimal.valueOf(200000)).build();
        BusinessException ex2 = assertThrows(BusinessException.class, () -> commandService.createTrip(10L, sameStation));
        assertEquals("INVALID_TRIP_ROUTE", ex2.getCode());

        // Non-positive basePrice
        CreatePartnerTripCommand zeroPrice = CreatePartnerTripCommand.builder()
                .tripCode("TRIP-1").vehicleId(5L).departureStationId(1L).arrivalStationId(2L)
                .departureTime(dep).arrivalTime(arr).basePrice(BigDecimal.ZERO).build();
        BusinessException ex3 = assertThrows(BusinessException.class, () -> commandService.createTrip(10L, zeroPrice));
        assertEquals("INVALID_BASE_PRICE", ex3.getCode());
    }

    @Test
    @DisplayName("BE-CRIT-02: onBookingRefunded enforces idempotency, uses historical commission rate, and logs balanceBefore")
    void testOnBookingRefundedIdempotencyAndHistoricalCommission() {
        Long tripId = 200L;
        Long bookingId = 501L;
        Long operatorId = 1L;

        when(partnerCatalogPort.findOperatorIdByTripId(tripId)).thenReturn(Optional.of(operatorId));
        when(partnerCatalogPort.isTripSettled(tripId)).thenReturn(false);
        when(transactionRepository.existsByBookingIdAndTransactionType(bookingId, WalletTransactionType.REFUND_REVERSAL))
                .thenReturn(false, true); // 1st call proceeds, 2nd call ignored

        // Original purchase had 10% commission rate even though operator rate may have changed later
        WalletTransaction originalCredit = WalletTransaction.builder()
                .bookingId(bookingId)
                .tripId(tripId)
                .transactionType(WalletTransactionType.TICKET_ESCROW_CREDIT)
                .grossAmount(BigDecimal.valueOf(1000000))
                .commissionRate(BigDecimal.valueOf(10.0))
                .commissionAmount(BigDecimal.valueOf(100000))
                .netAmount(BigDecimal.valueOf(900000))
                .build();
        when(transactionRepository.findByBookingIdAndTransactionType(bookingId, WalletTransactionType.TICKET_ESCROW_CREDIT))
                .thenReturn(Optional.of(originalCredit));

        OperatorWallet wallet = OperatorWallet.builder()
                .id(10L)
                .operatorId(operatorId)
                .pendingSettlementBalance(BigDecimal.valueOf(900000))
                .availableBalance(BigDecimal.valueOf(250000))
                .debtBalance(BigDecimal.ZERO)
                .build();
        when(walletRepository.findByOperatorIdForUpdate(operatorId)).thenReturn(Optional.of(wallet));

        BookingRefundedEvent event = new BookingRefundedEvent(
                "evt-ref-1", bookingId, "BKG-501", tripId,
                BigDecimal.valueOf(500000), 50, "Partial refund 50%", Instant.now()
        );

        // First call: deducts 500,000 - 10% = 450,000 from pendingSettlementBalance
        paymentEventListener.onBookingRefunded(event);
        assertEquals(BigDecimal.valueOf(450000), wallet.getPendingSettlementBalance());

        ArgumentCaptor<WalletTransaction> txCaptor = ArgumentCaptor.forClass(WalletTransaction.class);
        verify(transactionRepository, times(1)).save(txCaptor.capture());
        WalletTransaction savedTx = txCaptor.getValue();
        assertEquals(WalletTransactionType.REFUND_REVERSAL, savedTx.getTransactionType());
        assertEquals(BigDecimal.valueOf(10.0), savedTx.getCommissionRate());
        assertEquals(BigDecimal.valueOf(-450000), savedTx.getNetAmount());
        assertEquals(BigDecimal.valueOf(250000), savedTx.getBalanceBefore());
        assertEquals(BigDecimal.valueOf(250000), savedTx.getBalanceAfter());

        // Second call (duplicate event): ignored completely by idempotency guard
        paymentEventListener.onBookingRefunded(event);
        assertEquals(BigDecimal.valueOf(450000), wallet.getPendingSettlementBalance());
        verify(walletRepository, times(1)).save(wallet);
        verify(transactionRepository, times(1)).save(any(WalletTransaction.class));
    }

    @Test
    @DisplayName("BE-HIGH-02: createOperatorByAdmin links verified userId or provisions real ROLE_OPERATOR user")
    void testCreateOperatorByAdminUserLinkAndProvisioning() {
        // Case 1: Explicit userId provided -> verifies user exists and grants ROLE_OPERATOR
        RegisterOperatorCommand cmdWithUser = RegisterOperatorCommand.builder()
                .userId(77L)
                .businessName("Sao Viet Co")
                .brandName("Sao Viet")
                .taxCode("0101234567")
                .contactPhone("0901234567")
                .contactEmail("saoviet@velobus.vn")
                .build();
        when(operatorRepository.existsByTaxCode("0101234567")).thenReturn(false);
        when(partnerIdentityPort.existsUserById(77L)).thenReturn(true);
        when(operatorRepository.findByUserId(77L)).thenReturn(Optional.empty());
        when(operatorRepository.save(any(BusOperator.class))).thenAnswer(inv -> {
            BusOperator op = inv.getArgument(0);
            op.setId(11L);
            return op;
        });

        OperatorResponse resp1 = adminService.createOperatorByAdmin(cmdWithUser, 1L);
        assertEquals(77L, resp1.getUserId());
        verify(partnerIdentityPort, times(1)).grantOperatorRole(77L);

        // Case 2: No userId provided -> provisions real user via PartnerIdentityPort (never fake timestamp ID)
        RegisterOperatorCommand cmdAutoProvision = RegisterOperatorCommand.builder()
                .brandName("Thanh Buoi")
                .taxCode("0309998888")
                .contactPhone("19006079")
                .contactEmail("tb@velobus.vn")
                .build();
        when(operatorRepository.existsByTaxCode("0309998888")).thenReturn(false);
        when(partnerIdentityPort.provisionOperatorUser("0309998888", "tb@velobus.vn", "Thanh Buoi", "19006079"))
                .thenReturn(88L);

        OperatorResponse resp2 = adminService.createOperatorByAdmin(cmdAutoProvision, 1L);
        assertEquals(88L, resp2.getUserId());
        verify(partnerIdentityPort, times(1)).provisionOperatorUser("0309998888", "tb@velobus.vn", "Thanh Buoi", "19006079");

        // Case 3: Non-existent userId -> throws USER_NOT_FOUND
        RegisterOperatorCommand cmdInvalidUser = RegisterOperatorCommand.builder()
                .userId(999L)
                .brandName("Ghost Bus")
                .taxCode("0300001111")
                .build();
        when(operatorRepository.existsByTaxCode("0300001111")).thenReturn(false);
        when(partnerIdentityPort.existsUserById(999L)).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class, () -> adminService.createOperatorByAdmin(cmdInvalidUser, 1L));
        assertEquals("USER_NOT_FOUND", ex.getCode());
    }

    @Test
    @DisplayName("FQA-06: Operator Query Service - getMyTrips paginated with ownership filtering")
    void testGetMyTripsPaginated() {
        BusOperator op = BusOperator.builder().id(1L).userId(10L).businessName("FUTA").status(OperatorStatus.ACTIVE).build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(op));

        PartnerTripDto tripDto = PartnerTripDto.builder()
                .id(101L)
                .tripCode("FUTA-01")
                .operatorId(1L)
                .vehicleId(5L)
                .departureStationId(1L)
                .arrivalStationId(2L)
                .departureTime(LocalDateTime.now().plusDays(1))
                .arrivalTime(LocalDateTime.now().plusDays(1).plusHours(6))
                .basePrice(BigDecimal.valueOf(300000))
                .status("SCHEDULED")
                .build();

        when(partnerCatalogPort.findOperatorTrips(eq(1L), eq("SCHEDULED"), eq(5L), eq(0), eq(10)))
                .thenReturn(com.ticket.shared.dto.PageResponse.of(List.of(tripDto), 0, 10, 1));

        com.ticket.shared.dto.PageResponse<PartnerTripResponse> pageResp = queryService.getMyTrips(10L, "SCHEDULED", 5L, 0, 10);
        assertNotNull(pageResp);
        assertEquals(1, pageResp.getTotalElements());
        assertEquals(1, pageResp.getItems().size());
        assertEquals("FUTA-01", pageResp.getItems().get(0).getTripCode());
    }

    @Test
    @DisplayName("BE-MED-03: createTrip reads TURNAROUND_BUFFER_MINUTES dynamically from system_settings")
    void testCreateTripUsesDynamicTurnaroundBufferFromSystemSettings() {
        BusOperator op = BusOperator.builder().id(1L).userId(10L).status(OperatorStatus.ACTIVE).build();
        when(operatorRepository.findByUserId(10L)).thenReturn(Optional.of(op));

        Vehicle v = Vehicle.builder()
                .id(5L).operatorId(1L).plateNumber("51B-999.99").totalSeats(40)
                .seatRows(10).seatsPerRow(4).vipRows(2).status(VehicleStatus.ACTIVE).build();
        when(vehicleRepository.findByIdAndOperatorId(5L, 1L)).thenReturn(Optional.of(v));
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_TURNAROUND_BUFFER_MINUTES))
                .thenReturn(Optional.of(SystemSetting.builder().settingKey("TURNAROUND_BUFFER_MINUTES").settingValue("45").build()));

        LocalDateTime dep = LocalDateTime.of(2026, 12, 10, 8, 0);
        LocalDateTime arr = LocalDateTime.of(2026, 12, 10, 12, 0);
        CreatePartnerTripCommand cmd = CreatePartnerTripCommand.builder()
                .tripCode("DYN-45")
                .vehicleId(5L)
                .departureStationId(1L)
                .arrivalStationId(2L)
                .departureTime(dep)
                .arrivalTime(arr)
                .basePrice(BigDecimal.valueOf(300000))
                .build();

        when(partnerCatalogPort.checkVehicleScheduleOverlap(5L, dep.minusMinutes(45), arr.plusMinutes(45), null))
                .thenReturn(false);
        when(partnerCatalogPort.createPartnerTrip(eq(1L), eq(5L), eq("DYN-45"), eq(1L), eq(2L), eq(dep), eq(arr), any(), eq(10), eq(4), eq(2)))
                .thenReturn(1001L);

        PartnerTripResponse resp = commandService.createTrip(10L, cmd);

        assertEquals(1001L, resp.getId());
        verify(partnerCatalogPort).checkVehicleScheduleOverlap(5L, dep.minusMinutes(45), arr.plusMinutes(45), null);
    }

    @Test
    @DisplayName("BE-MED-03: PartnerQueryServiceImpl resolves dynamic settings with safe fallbacks")
    void testQueryServiceDynamicSystemSettingsAndFallbacks() {
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_PLATFORM_NAME))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("VeloBus Express").build()));
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SUPPORT_HOTLINE))
                .thenReturn(Optional.empty());
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_SEAT_HOLD_TTL_MINUTES))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("15").build()));
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_TURNAROUND_BUFFER_MINUTES))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("invalid-number").build()));
        when(systemSettingRepository.findByKey(PartnerAdminServiceImpl.SETTING_ESCROW_SETTLEMENT_DELAY_HOURS))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("4").build()));

        assertEquals("VeloBus Express", queryService.getPlatformName());
        assertEquals("1900-6067", queryService.getSupportHotline());
        assertEquals(15, queryService.getSeatHoldTtlMinutes());
        assertEquals(30, queryService.getTurnaroundBufferMinutes()); // fallback on invalid value
        assertEquals(4, queryService.getEscrowSettlementDelayHours());
    }

    @Test
    @DisplayName("TENANT-ISO-01: Cross-tenant IDOR attempts across Partner vehicles, drivers, trips, wallet & banners are blocked")
    void testPartnerApiTenantIsolationAcrossAllResources() {
        Long userAId = 10L;
        Long operatorAId = 1L;
        Long foreignVehicleId = 999L;
        Long foreignDriverId = 888L;

        BusOperator operatorA = BusOperator.builder()
                .id(operatorAId).userId(userAId).status(OperatorStatus.ACTIVE).build();
        when(operatorRepository.findByUserId(userAId)).thenReturn(Optional.of(operatorA));

        // 1. Cross-tenant Vehicle mutations must be rejected using findByIdAndOperatorId
        when(vehicleRepository.findByIdAndOperatorId(foreignVehicleId, operatorAId)).thenReturn(Optional.empty());
        VehicleCommand vehicleCmd = new VehicleCommand();
        vehicleCmd.setPlateNumber("51B-999.99");
        vehicleCmd.setModelName("Thaco");
        vehicleCmd.setVehicleType(VehicleType.LIMOUSINE);
        vehicleCmd.setTotalSeats(34);

        BusinessException updateVehicleEx = assertThrows(BusinessException.class,
                () -> commandService.updateVehicle(userAId, foreignVehicleId, vehicleCmd));
        assertEquals("VEHICLE_NOT_FOUND", updateVehicleEx.getCode());

        assertThrows(BusinessException.class,
                () -> commandService.setVehicleMaintenance(userAId, foreignVehicleId));
        assertThrows(BusinessException.class,
                () -> commandService.activateVehicle(userAId, foreignVehicleId));

        // 2. Cross-tenant Driver mutation must be rejected
        when(driverRepository.findByIdAndOperatorId(foreignDriverId, operatorAId)).thenReturn(Optional.empty());
        DriverCommand driverCmd = new DriverCommand();
        driverCmd.setFullName("Driver B");
        driverCmd.setPhone("0901234567");
        driverCmd.setLicenseNumber("FC-999999");

        BusinessException updateDriverEx = assertThrows(BusinessException.class,
                () -> commandService.updateDriver(userAId, foreignDriverId, driverCmd));
        assertEquals("DRIVER_NOT_FOUND", updateDriverEx.getCode());

        // 3. Cross-tenant Trip creation with another operator's vehicle must be rejected
        CreatePartnerTripCommand tripCmd = new CreatePartnerTripCommand();
        tripCmd.setTripCode("IDOR-01");
        tripCmd.setVehicleId(foreignVehicleId);
        tripCmd.setDepartureStationId(1L);
        tripCmd.setArrivalStationId(2L);
        tripCmd.setDepartureTime(LocalDateTime.now().plusDays(1));
        tripCmd.setArrivalTime(LocalDateTime.now().plusDays(1).plusHours(3));
        tripCmd.setBasePrice(new BigDecimal("250000"));

        BusinessException createTripEx = assertThrows(BusinessException.class,
                () -> commandService.createTrip(userAId, tripCmd));
        assertEquals("VEHICLE_NOT_FOUND", createTripEx.getCode());

        // 4. All Partner read queries must strictly scope by operatorA's ID derived from Principal
        when(vehicleRepository.findByOperatorId(operatorAId)).thenReturn(List.of());
        when(driverRepository.findByOperatorId(operatorAId)).thenReturn(List.of());
        when(walletRepository.findByOperatorId(operatorAId)).thenReturn(Optional.empty());
        when(transactionRepository.findByOperatorId(operatorAId)).thenReturn(List.of());
        when(withdrawalRepository.findByOperatorId(operatorAId)).thenReturn(List.of());
        when(bannerRepository.findByOperatorId(operatorAId)).thenReturn(List.of());
        when(partnerCatalogPort.findOperatorTrips(operatorAId, null, foreignVehicleId, 0, 10))
                .thenReturn(com.ticket.shared.dto.PageResponse.of(List.of(), 0, 10, 0));

        queryService.getMyVehicles(userAId);
        queryService.getMyDrivers(userAId);
        queryService.getMyWallet(userAId);
        queryService.getMyWalletTransactions(userAId);
        queryService.getMyWithdrawalRequests(userAId);
        queryService.getMyBanners(userAId);
        queryService.getMyTrips(userAId, null, foreignVehicleId, 0, 10);

        verify(vehicleRepository).findByOperatorId(operatorAId);
        verify(driverRepository).findByOperatorId(operatorAId);
        verify(walletRepository).findByOperatorId(operatorAId);
        verify(transactionRepository).findByOperatorId(operatorAId);
        verify(withdrawalRepository).findByOperatorId(operatorAId);
        verify(bannerRepository).findByOperatorId(operatorAId);
        verify(partnerCatalogPort).findOperatorTrips(operatorAId, null, foreignVehicleId, 0, 10);
    }
}
