package com.ticket.adapter;

import com.ticket.booking.application.usecase.ConfirmBookingUseCase;
import com.ticket.booking.domain.model.Booking;
import com.ticket.booking.domain.model.BookingStatus;
import com.ticket.booking.domain.repository.BookingRepository;
import com.ticket.identity.domain.model.User;
import com.ticket.identity.domain.repository.UserRepository;
import com.ticket.payment.domain.port.PaymentBookingConfirmPort;
import com.ticket.payment.domain.port.PaymentBookingPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentCrossContextAdaptersTest {

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private ConfirmBookingUseCase confirmBookingUseCase;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private PaymentBookingPortAdapter bookingPortAdapter;
    @InjectMocks
    private PaymentBookingConfirmPortAdapter confirmPortAdapter;
    @InjectMocks
    private PaymentIdentityPortAdapter identityPortAdapter;

    @Test
    void paymentBookingPortAdapter_whenFound_shouldReturnSnapshot() {
        Booking booking = Booking.builder()
                .id(101L)
                .bookingReference("BKG_SNAPSHOT")
                .userId(5L)
                .totalAmount(BigDecimal.valueOf(1500000))
                .status(BookingStatus.HELD)
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .build();

        when(bookingRepository.findByReference("BKG_SNAPSHOT")).thenReturn(Optional.of(booking));

        Optional<PaymentBookingPort.BookingSnapshot> snapshot = bookingPortAdapter.findBookingByReference("BKG_SNAPSHOT");

        assertThat(snapshot).isPresent();
        assertThat(snapshot.get().id()).isEqualTo(101L);
        assertThat(snapshot.get().totalAmount()).isEqualByComparingTo(BigDecimal.valueOf(1500000));
        assertThat(snapshot.get().isHeld()).isTrue();
        // BE-MED-02: Snapshot lookup must NOT trigger an eager SELECT on users table
        assertThat(snapshot.get().customerEmail()).isNull();
        verifyNoInteractions(userRepository);
    }

    @Test
    void paymentBookingPortAdapter_findCustomerEmailByUserId_shouldFetchEmailLazily() {
        User user = User.builder()
                .id(5L)
                .email("lazy.customer@velobus.vn")
                .build();
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));

        Optional<String> email = bookingPortAdapter.findCustomerEmailByUserId(5L);

        assertThat(email).isPresent().contains("lazy.customer@velobus.vn");
    }

    @Test
    void paymentBookingConfirmPortAdapter_whenConfirmed_shouldReturnConfirmed() {
        when(confirmBookingUseCase.confirmWithOutcome(eq(101L), any(LocalDateTime.class)))
                .thenReturn(ConfirmBookingUseCase.ConfirmationOutcome.CONFIRMED);

        PaymentBookingConfirmPort.BookingConfirmResult result = confirmPortAdapter.confirmBooking(101L, LocalDateTime.now());

        assertThat(result).isEqualTo(PaymentBookingConfirmPort.BookingConfirmResult.CONFIRMED);
    }

    @Test
    void paymentBookingConfirmPortAdapter_whenExpired_shouldReturnReconciliationRequired() {
        Booking booking = Booking.builder()
                .id(101L)
                .status(BookingStatus.EXPIRED)
                .build();

        when(confirmBookingUseCase.confirmWithOutcome(eq(101L), any(LocalDateTime.class)))
                .thenReturn(ConfirmBookingUseCase.ConfirmationOutcome.EXPIRED_OR_INVALID);
        when(bookingRepository.findById(101L)).thenReturn(Optional.of(booking));

        PaymentBookingConfirmPort.BookingConfirmResult result = confirmPortAdapter.confirmBooking(101L, LocalDateTime.now());

        assertThat(result).isEqualTo(PaymentBookingConfirmPort.BookingConfirmResult.EXPIRED_RECONCILIATION_REQUIRED);
    }

    @Test
    void paymentBookingConfirmPortAdapter_whenAlreadyConfirmed_shouldReturnAlreadyConfirmed() {
        when(confirmBookingUseCase.confirmWithOutcome(eq(102L), any(LocalDateTime.class)))
                .thenReturn(ConfirmBookingUseCase.ConfirmationOutcome.ALREADY_CONFIRMED);

        PaymentBookingConfirmPort.BookingConfirmResult result = confirmPortAdapter.confirmBooking(102L, LocalDateTime.now());

        assertThat(result).isEqualTo(PaymentBookingConfirmPort.BookingConfirmResult.ALREADY_CONFIRMED);
    }

    @Test
    void paymentBookingConfirmPortAdapter_whenExceptionThrown_shouldPropagateWithoutSwallowingRollbackOnly() {
        when(confirmBookingUseCase.confirmWithOutcome(eq(103L), any(LocalDateTime.class)))
                .thenThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(Booking.class, 103L));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> confirmPortAdapter.confirmBooking(103L, LocalDateTime.now()))
                .isInstanceOf(org.springframework.orm.ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void paymentBookingConfirmPortAdapter_whenInfrastructureRuntimeExceptionThrown_shouldPropagateForRollback() {
        when(confirmBookingUseCase.confirmWithOutcome(eq(104L), any(LocalDateTime.class)))
                .thenThrow(new RuntimeException("Simulated DB connection failure"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> confirmPortAdapter.confirmBooking(104L, LocalDateTime.now()))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Simulated DB connection failure");
    }

    @Test
    void paymentIdentityPortAdapter_whenActiveUser_shouldReturnId() {
        User user = User.builder()
                .id(7L)
                .username("customer_active")
                .build();

        when(userRepository.findByUsername("customer_active")).thenReturn(Optional.of(user));

        Optional<Long> userId = identityPortAdapter.findActiveUserIdByUsername("customer_active");

        assertThat(userId).isPresent().contains(7L);
    }
}
