package com.ticket.partner.infrastructure.scheduler;

import com.ticket.partner.application.listener.PartnerPaymentEventListener;
import com.ticket.partner.application.service.PartnerAdminServiceImpl;
import com.ticket.partner.application.usecase.PartnerQueryService;
import com.ticket.partner.domain.model.OperatorWallet;
import com.ticket.partner.domain.model.SystemSetting;
import com.ticket.partner.domain.model.WalletTransaction;
import com.ticket.partner.domain.model.WalletTransactionType;
import com.ticket.partner.domain.port.OperatorWalletRepository;
import com.ticket.partner.domain.port.PartnerCatalogPort;
import com.ticket.partner.domain.port.SystemSettingRepository;
import com.ticket.partner.domain.port.UnsettledTripDto;
import com.ticket.partner.domain.port.WalletTransactionRepository;
import com.ticket.shared.event.BookingRefundedEvent;
import com.ticket.shared.event.PaymentConfirmedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Escrow Settlement Scheduler Unit Tests")
class EscrowSettlementSchedulerTest {

    @Mock
    private PartnerCatalogPort partnerCatalogPort;
    @Mock
    private PartnerQueryService partnerQueryService;
    @Mock
    private OperatorWalletRepository walletRepository;
    @Mock
    private WalletTransactionRepository transactionRepository;

    private EscrowSettlementScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new EscrowSettlementScheduler(
                partnerCatalogPort, partnerQueryService, walletRepository, transactionRepository
        );
    }

    @Test
    @DisplayName("ProcessEscrowSettlements - Successfully settles completed trips")
    void testProcessEscrowSettlementsSuccess() {
        LocalDateTime tripTime = LocalDateTime.now().minusHours(3);
        UnsettledTripDto trip1 = new UnsettledTripDto(101L, 1L, tripTime);

        when(partnerCatalogPort.findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(0L), eq(100)))
                .thenReturn(List.of(trip1));

        // Total sales: 2,000,000 VND
        when(partnerCatalogPort.getTotalTicketSalesByTripId(101L))
                .thenReturn(BigDecimal.valueOf(2000000));
        when(partnerCatalogPort.markTripSettledIfUnsettled(101L)).thenReturn(true);

        // Commission rate: 10%
        when(partnerQueryService.getEffectiveCommissionRate(1L))
                .thenReturn(BigDecimal.valueOf(10.0));

        OperatorWallet wallet = OperatorWallet.builder()
                .id(10L)
                .operatorId(1L)
                .pendingSettlementBalance(BigDecimal.valueOf(1800000))
                .availableBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();
        when(walletRepository.findByOperatorIdForUpdate(1L)).thenReturn(Optional.of(wallet));

        scheduler.processEscrowSettlements();

        // 2,000,000 - 10% = 1,800,000 net credited to available balance
        assertEquals(BigDecimal.valueOf(1800000), wallet.getAvailableBalance());
        assertEquals(BigDecimal.ZERO, wallet.getPendingSettlementBalance());

        verify(walletRepository, times(1)).save(wallet);
        verify(transactionRepository, times(1)).save(any(WalletTransaction.class));
        verify(partnerCatalogPort, times(1)).markTripSettledIfUnsettled(101L);
    }

    @Test
    @DisplayName("BE-CRIT-02: Partial 50% refund + commission change before settlement settles exact remaining balance and zeroes pending")
    void testPartialRefundAndCommissionChangeBeforeSettlement() {
        Long tripId = 501L;
        Long operatorId = 7L;
        Long bookingId = 9001L;

        OperatorWallet wallet = OperatorWallet.builder()
                .id(77L)
                .operatorId(operatorId)
                .pendingSettlementBalance(BigDecimal.ZERO)
                .availableBalance(BigDecimal.ZERO)
                .lockedBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();

        List<WalletTransaction> ledger = new ArrayList<>();

        when(partnerCatalogPort.findOperatorIdByTripId(tripId)).thenReturn(Optional.of(operatorId));
        when(partnerCatalogPort.isTripSettled(tripId)).thenReturn(false);
        when(partnerCatalogPort.markTripSettledIfUnsettled(tripId)).thenReturn(true);

        // Simulate atomic pending credit on the shared wallet object
        doAnswer(inv -> {
            wallet.creditPending(inv.getArgument(1));
            return null;
        }).when(walletRepository).creditPendingAtomic(eq(operatorId), any(BigDecimal.class));
        when(walletRepository.findByOperatorId(operatorId)).thenReturn(Optional.of(wallet));
        when(walletRepository.findByOperatorIdForUpdate(operatorId)).thenReturn(Optional.of(wallet));
        when(walletRepository.save(any(OperatorWallet.class))).thenAnswer(inv -> inv.getArgument(0));

        // Simulate in-memory ledger backed by WalletTransactionRepository
        when(transactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> {
            WalletTransaction tx = inv.getArgument(0);
            ledger.add(tx);
            return tx;
        });
        when(transactionRepository.existsByBookingIdAndTransactionType(eq(bookingId), any())).thenAnswer(inv -> {
            WalletTransactionType type = inv.getArgument(1);
            return ledger.stream().anyMatch(t -> bookingId.equals(t.getBookingId()) && type == t.getTransactionType());
        });
        when(transactionRepository.findByBookingIdAndTransactionType(eq(bookingId), any())).thenAnswer(inv -> {
            WalletTransactionType type = inv.getArgument(1);
            return ledger.stream().filter(t -> bookingId.equals(t.getBookingId()) && type == t.getTransactionType()).findFirst();
        });
        when(transactionRepository.findByTripIdAndTransactionTypeIn(eq(tripId), any())).thenAnswer(inv -> {
            Collection<WalletTransactionType> types = inv.getArgument(1);
            return ledger.stream().filter(t -> tripId.equals(t.getTripId()) && types.contains(t.getTransactionType())).toList();
        });

        PartnerPaymentEventListener listener = new PartnerPaymentEventListener(
                partnerCatalogPort, partnerQueryService, walletRepository, transactionRepository
        );

        // Step 1: Buy 1,000,000 VND ticket at 10% commission -> pending becomes 900,000
        when(partnerQueryService.getEffectiveCommissionRate(operatorId)).thenReturn(BigDecimal.valueOf(10.0));
        listener.onPaymentConfirmed(new PaymentConfirmedEvent(
                "evt-pay-1", "PAY-9001", "BKG-9001", bookingId, 50L, tripId,
                "cust@test.com", "0901234567", "Nguyen Van A",
                BigDecimal.valueOf(1000000), List.of("01A"), Instant.now()
        ));
        assertEquals(BigDecimal.valueOf(900000), wallet.getPendingSettlementBalance());

        // Step 2: Admin changes operator commission rate to 20% BEFORE refund & settlement
        lenient().when(partnerQueryService.getEffectiveCommissionRate(operatorId)).thenReturn(BigDecimal.valueOf(20.0));

        // Step 3: Refund 50% (500,000 VND) before settlement -> MUST use historical 10% -> net deduction 450,000 -> pending = 450,000
        BookingRefundedEvent refundEvent = new BookingRefundedEvent(
                "evt-ref-1", bookingId, "BKG-9001", tripId,
                BigDecimal.valueOf(500000), 50, "50% partial refund", Instant.now()
        );
        listener.onBookingRefunded(refundEvent);
        // Duplicate refund event must be ignored by idempotency check
        listener.onBookingRefunded(refundEvent);

        assertEquals(BigDecimal.valueOf(450000), wallet.getPendingSettlementBalance());
        assertEquals(BigDecimal.ZERO, wallet.getAvailableBalance());

        // Step 4: Run EscrowSettlementScheduler -> pending MUST go to 0 and available MUST receive 450,000!
        scheduler.settleTrip(new UnsettledTripDto(tripId, operatorId, LocalDateTime.now().minusHours(3)));

        assertEquals(BigDecimal.ZERO, wallet.getPendingSettlementBalance(), "Pending settlement must be completely drained to 0");
        assertEquals(BigDecimal.valueOf(450000), wallet.getAvailableBalance(), "Available balance must receive exact remaining 450,000 VND");
        assertEquals(BigDecimal.ZERO, wallet.getDebtBalance());
        verify(partnerCatalogPort, never()).getTotalTicketSalesByTripId(tripId);
    }

    @Test
    @DisplayName("BE-CRIT-02: 100% refunded trip locks wallet first, uses atomic markTripSettledIfUnsettled, and does not mutate wallet")
    void testFullyRefundedTripMarksSettledWithZeroNet() {
        Long tripId = 502L;
        Long operatorId = 8L;
        OperatorWallet wallet = OperatorWallet.builder()
                .id(88L)
                .operatorId(operatorId)
                .pendingSettlementBalance(BigDecimal.ZERO)
                .availableBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();
        WalletTransaction credit = WalletTransaction.builder()
                .tripId(tripId)
                .transactionType(WalletTransactionType.TICKET_ESCROW_CREDIT)
                .grossAmount(BigDecimal.valueOf(1000000))
                .commissionAmount(BigDecimal.valueOf(100000))
                .netAmount(BigDecimal.valueOf(900000))
                .build();
        WalletTransaction reversal = WalletTransaction.builder()
                .tripId(tripId)
                .transactionType(WalletTransactionType.REFUND_REVERSAL)
                .grossAmount(BigDecimal.valueOf(1000000))
                .commissionAmount(BigDecimal.valueOf(100000))
                .netAmount(BigDecimal.valueOf(-900000))
                .build();

        when(walletRepository.findByOperatorIdForUpdate(operatorId)).thenReturn(Optional.of(wallet));
        when(transactionRepository.findByTripIdAndTransactionTypeIn(eq(tripId), any()))
                .thenReturn(List.of(credit, reversal));
        when(partnerCatalogPort.markTripSettledIfUnsettled(tripId)).thenReturn(true);

        scheduler.settleTrip(new UnsettledTripDto(tripId, operatorId, LocalDateTime.now().minusHours(3)));

        InOrder inOrder = inOrder(walletRepository, transactionRepository, partnerCatalogPort);
        inOrder.verify(walletRepository).findByOperatorIdForUpdate(operatorId);
        inOrder.verify(transactionRepository).findByTripIdAndTransactionTypeIn(eq(tripId), any());
        inOrder.verify(partnerCatalogPort).markTripSettledIfUnsettled(tripId);
        verify(walletRepository, never()).save(any());
    }

    @Test
    @DisplayName("ProcessEscrowSettlements - Zero sales trip locks wallet first and marks settled atomically without balance change")
    void testProcessEscrowSettlementsZeroSales() {
        LocalDateTime tripTime = LocalDateTime.now().minusHours(4);
        UnsettledTripDto trip = new UnsettledTripDto(102L, 1L, tripTime);
        OperatorWallet wallet = OperatorWallet.builder()
                .id(12L)
                .operatorId(1L)
                .pendingSettlementBalance(BigDecimal.ZERO)
                .availableBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();

        when(partnerCatalogPort.findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(0L), eq(100)))
                .thenReturn(List.of(trip));
        when(walletRepository.findByOperatorIdForUpdate(1L)).thenReturn(Optional.of(wallet));
        when(partnerCatalogPort.getTotalTicketSalesByTripId(102L))
                .thenReturn(BigDecimal.ZERO);
        when(partnerCatalogPort.markTripSettledIfUnsettled(102L)).thenReturn(true);

        scheduler.processEscrowSettlements();

        InOrder inOrder = inOrder(walletRepository, partnerCatalogPort);
        inOrder.verify(walletRepository).findByOperatorIdForUpdate(1L);
        inOrder.verify(partnerCatalogPort).getTotalTicketSalesByTripId(102L);
        inOrder.verify(partnerCatalogPort).markTripSettledIfUnsettled(102L);
        verify(walletRepository, never()).save(any());
    }

    @Test
    @DisplayName("ProcessEscrowSettlements executes each trip in an independent TransactionTemplate transaction and isolates failures")
    void testProcessEscrowSettlementsUsesIndependentTransactionPerTrip() {
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus status1 = new SimpleTransactionStatus();
        TransactionStatus status2 = new SimpleTransactionStatus();
        when(txManager.getTransaction(any(TransactionDefinition.class))).thenReturn(status1, status2);

        EscrowSettlementScheduler txScheduler = new EscrowSettlementScheduler(
                partnerCatalogPort, partnerQueryService, walletRepository, transactionRepository, null, txManager
        );

        UnsettledTripDto failingTrip = new UnsettledTripDto(201L, 1L, LocalDateTime.now().minusHours(3));
        UnsettledTripDto succeedingTrip = new UnsettledTripDto(202L, 2L, LocalDateTime.now().minusHours(3));
        when(partnerCatalogPort.findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(0L), eq(100)))
                .thenReturn(List.of(failingTrip, succeedingTrip));

        // Trip 1 fails inside transaction
        when(walletRepository.findByOperatorIdForUpdate(1L)).thenThrow(new RuntimeException("Simulated DB lock timeout"));

        // Trip 2 succeeds in its own independent transaction
        OperatorWallet wallet2 = OperatorWallet.builder()
                .id(20L)
                .operatorId(2L)
                .pendingSettlementBalance(BigDecimal.valueOf(900000))
                .availableBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();
        WalletTransaction credit2 = WalletTransaction.builder()
                .tripId(202L)
                .transactionType(WalletTransactionType.TICKET_ESCROW_CREDIT)
                .grossAmount(BigDecimal.valueOf(1000000))
                .commissionAmount(BigDecimal.valueOf(100000))
                .netAmount(BigDecimal.valueOf(900000))
                .build();
        when(walletRepository.findByOperatorIdForUpdate(2L)).thenReturn(Optional.of(wallet2));
        when(transactionRepository.findByTripIdAndTransactionTypeIn(eq(202L), any())).thenReturn(List.of(credit2));
        when(partnerCatalogPort.markTripSettledIfUnsettled(202L)).thenReturn(true);

        txScheduler.processEscrowSettlements();

        verify(txManager, times(2)).getTransaction(any(TransactionDefinition.class));
        verify(txManager, times(1)).rollback(status1);
        verify(txManager, times(1)).commit(status2);
        assertEquals(BigDecimal.valueOf(900000), wallet2.getAvailableBalance());
        assertEquals(BigDecimal.ZERO, wallet2.getPendingSettlementBalance());
    }

    @Test
    @DisplayName("SettleTrip locks wallet before reading ledger and skips wallet mutation if atomic markTripSettledIfUnsettled returns false")
    void testSettleTripLockOrderAndAlreadySettledGuard() {
        Long tripId = 601L;
        Long operatorId = 9L;
        OperatorWallet wallet = OperatorWallet.builder()
                .id(99L)
                .operatorId(operatorId)
                .pendingSettlementBalance(BigDecimal.valueOf(900000))
                .availableBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();
        WalletTransaction credit = WalletTransaction.builder()
                .tripId(tripId)
                .transactionType(WalletTransactionType.TICKET_ESCROW_CREDIT)
                .grossAmount(BigDecimal.valueOf(1000000))
                .commissionAmount(BigDecimal.valueOf(100000))
                .netAmount(BigDecimal.valueOf(900000))
                .build();

        when(walletRepository.findByOperatorIdForUpdate(operatorId)).thenReturn(Optional.of(wallet));
        when(transactionRepository.findByTripIdAndTransactionTypeIn(eq(tripId), any())).thenReturn(List.of(credit));
        when(partnerCatalogPort.markTripSettledIfUnsettled(tripId)).thenReturn(false);

        scheduler.settleTrip(new UnsettledTripDto(tripId, operatorId, LocalDateTime.now().minusHours(3)));

        InOrder inOrder = inOrder(walletRepository, transactionRepository, partnerCatalogPort);
        inOrder.verify(walletRepository).findByOperatorIdForUpdate(operatorId);
        inOrder.verify(transactionRepository).findByTripIdAndTransactionTypeIn(eq(tripId), any());
        inOrder.verify(partnerCatalogPort).markTripSettledIfUnsettled(tripId);
        verify(walletRepository, never()).save(any());
        verify(transactionRepository, never()).save(any());
        assertEquals(BigDecimal.ZERO, wallet.getAvailableBalance());
    }

    @Test
    @DisplayName("BE-MED-03: processEscrowSettlements reads ESCROW_SETTLEMENT_DELAY_HOURS dynamically from SystemSettingRepository")
    void testProcessEscrowSettlementsUsesDynamicDelayHours() {
        SystemSettingRepository settingRepo = mock(SystemSettingRepository.class);
        when(settingRepo.findByKey(PartnerAdminServiceImpl.SETTING_ESCROW_SETTLEMENT_DELAY_HOURS))
                .thenReturn(Optional.of(SystemSetting.builder().settingValue("6").build()));

        EscrowSettlementScheduler dynamicScheduler = new EscrowSettlementScheduler(
                partnerCatalogPort, partnerQueryService, walletRepository, transactionRepository, settingRepo
        );

        when(partnerCatalogPort.findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(0L), eq(100))).thenReturn(List.of());

        LocalDateTime beforeCall = LocalDateTime.now();
        dynamicScheduler.processEscrowSettlements();
        LocalDateTime afterCall = LocalDateTime.now();

        org.mockito.ArgumentCaptor<LocalDateTime> thresholdCaptor = org.mockito.ArgumentCaptor.forClass(LocalDateTime.class);
        verify(partnerCatalogPort).findUnsettledTripsBeforeAfterId(thresholdCaptor.capture(), eq(0L), eq(100));

        LocalDateTime captured = thresholdCaptor.getValue();
        org.junit.jupiter.api.Assertions.assertFalse(captured.isBefore(beforeCall.minusHours(6).minusSeconds(2)));
        org.junit.jupiter.api.Assertions.assertFalse(captured.isAfter(afterCall.minusHours(6).plusSeconds(2)));
    }

    @Test
    @DisplayName("REV-03: ProcessEscrowSettlements advances keyset cursor past 100 failing trips to settle subsequent valid trips")
    void testProcessEscrowSettlementsAdvancesCursorPastFailingBatch() {
        LocalDateTime tripTime = LocalDateTime.now().minusHours(3);
        java.util.List<UnsettledTripDto> poisonedBatch = java.util.stream.IntStream.rangeClosed(1, 100)
                .mapToObj(i -> new UnsettledTripDto((long) i, 1L, tripTime))
                .toList();
        UnsettledTripDto healthyTrip = new UnsettledTripDto(101L, 2L, tripTime);

        when(partnerCatalogPort.findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(0L), eq(100)))
                .thenReturn(poisonedBatch);
        when(partnerCatalogPort.findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(100L), eq(100)))
                .thenReturn(List.of(healthyTrip));

        when(walletRepository.findByOperatorIdForUpdate(1L))
                .thenThrow(new RuntimeException("Simulated persistent wallet error on operator 1"));

        OperatorWallet healthyWallet = OperatorWallet.builder()
                .id(20L)
                .operatorId(2L)
                .pendingSettlementBalance(BigDecimal.valueOf(900000))
                .availableBalance(BigDecimal.ZERO)
                .debtBalance(BigDecimal.ZERO)
                .build();
        when(walletRepository.findByOperatorIdForUpdate(2L)).thenReturn(Optional.of(healthyWallet));
        when(partnerCatalogPort.getTotalTicketSalesByTripId(101L)).thenReturn(BigDecimal.valueOf(1000000));
        when(partnerCatalogPort.markTripSettledIfUnsettled(101L)).thenReturn(true);
        when(partnerQueryService.getEffectiveCommissionRate(2L)).thenReturn(BigDecimal.valueOf(10.0));

        scheduler.processEscrowSettlements();

        verify(partnerCatalogPort).findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(0L), eq(100));
        verify(partnerCatalogPort).findUnsettledTripsBeforeAfterId(any(LocalDateTime.class), eq(100L), eq(100));
        verify(partnerCatalogPort).markTripSettledIfUnsettled(101L);
        verify(walletRepository).save(healthyWallet);
    }
}
