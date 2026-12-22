package com.ticket.notification.application;

import com.ticket.notification.application.dto.GenerateLinkTokenResponse;
import com.ticket.notification.application.dto.RegisterDeviceTokenCommand;
import com.ticket.notification.application.dto.TelegramInboundUpdateDto;
import com.ticket.notification.application.service.NotificationCommandServiceImpl;
import com.ticket.notification.domain.model.DeviceType;
import com.ticket.notification.domain.model.Notification;
import com.ticket.notification.domain.model.NotificationChannel;
import com.ticket.notification.domain.model.NotificationStatus;
import com.ticket.notification.domain.model.NotificationType;
import com.ticket.notification.domain.model.TelegramAccountLink;
import com.ticket.notification.domain.model.UserDeviceToken;
import com.ticket.notification.domain.port.*;
import com.ticket.shared.dto.PageResponse;
import com.ticket.shared.event.PaymentConfirmedEvent;
import com.ticket.shared.event.ReconciliationAlertEvent;
import com.ticket.shared.exception.ForbiddenException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Notification Application Service Unit Tests")
class NotificationApplicationTest {

    @Mock private UserDeviceTokenRepository userDeviceTokenRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private TelegramAccountLinkRepository telegramAccountLinkRepository;
    @Mock private TelegramLinkTokenPort telegramLinkTokenPort;
    @Mock private PushNotificationPort pushNotificationPort;
    @Mock private EmailSenderPort emailSenderPort;
    @Mock private TelegramBotPort telegramBotPort;
    @Mock private NotificationCatalogPort notificationCatalogPort;
    @Mock private NotificationBookingPort notificationBookingPort;
    @Mock private NotificationIdentityPort notificationIdentityPort;

    private NotificationCommandServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new NotificationCommandServiceImpl(
                userDeviceTokenRepository,
                notificationRepository,
                telegramAccountLinkRepository,
                telegramLinkTokenPort,
                pushNotificationPort,
                emailSenderPort,
                telegramBotPort,
                notificationCatalogPort,
                notificationBookingPort,
                notificationIdentityPort
        );
    }

    @Test
    @DisplayName("Register new FCM Device Token should save successfully")
    void testRegisterDeviceToken_NewToken() {
        when(userDeviceTokenRepository.findByFcmToken("fcm-token-123")).thenReturn(Optional.empty());

        RegisterDeviceTokenCommand command = RegisterDeviceTokenCommand.builder()
                .userId(1L)
                .fcmToken("fcm-token-123")
                .deviceType("ANDROID")
                .build();

        service.execute(command);

        verify(userDeviceTokenRepository).save(argThat(token ->
                token.getUserId().equals(1L) &&
                token.getFcmToken().equals("fcm-token-123") &&
                token.getDeviceType() == DeviceType.ANDROID
        ));
    }

    @Test
    @DisplayName("Register existing FCM Device Token with different user should reassign ownership")
    void testRegisterDeviceToken_ReassignOwnership() {
        UserDeviceToken existing = UserDeviceToken.builder()
                .id(10L)
                .userId(1L)
                .fcmToken("fcm-token-123")
                .deviceType(DeviceType.WEB)
                .lastActiveAt(LocalDateTime.now().minusDays(1))
                .build();

        when(userDeviceTokenRepository.findByFcmToken("fcm-token-123")).thenReturn(Optional.of(existing));

        RegisterDeviceTokenCommand command = RegisterDeviceTokenCommand.builder()
                .userId(2L)
                .fcmToken("fcm-token-123")
                .deviceType("WEB")
                .build();

        service.execute(command);

        assertEquals(2L, existing.getUserId());
        verify(userDeviceTokenRepository).save(existing);
    }

    @Test
    @DisplayName("Generate Telegram Link Token for Admin should succeed")
    void testGenerateTelegramLinkToken_AdminSuccess() {
        NotificationIdentityPort.UserProfileSnapshot user = new NotificationIdentityPort.UserProfileSnapshot(
                1L, "admin", "admin@ticket.com", "Admin User", "0912345678", "ROLE_ADMIN", false
        );
        when(notificationIdentityPort.getUserProfile(1L)).thenReturn(Optional.of(user));
        when(telegramLinkTokenPort.generateToken(eq(1L), eq("ROLE_ADMIN"), eq("admin"), any(Duration.class)))
                .thenReturn("TOKEN123");

        GenerateLinkTokenResponse response = service.execute(1L);

        assertNotNull(response);
        assertEquals("TOKEN123", response.token());
        assertTrue(response.instructions().contains("/link TOKEN123"));
    }

    @Test
    @DisplayName("Generate Telegram Link Token for Locked User should throw ForbiddenException")
    void testGenerateTelegramLinkToken_LockedUser() {
        NotificationIdentityPort.UserProfileSnapshot user = new NotificationIdentityPort.UserProfileSnapshot(
                2L, "locked_admin", "locked@ticket.com", "Locked Admin", "0912345678", "ROLE_ADMIN", true
        );
        when(notificationIdentityPort.getUserProfile(2L)).thenReturn(Optional.of(user));

        assertThrows(ForbiddenException.class, () -> service.execute(2L));
        verify(telegramLinkTokenPort, never()).generateToken(any(), any(), any(), any());
    }

    @Test
    @DisplayName("Process Telegram /link with valid token should link chat_id successfully")
    void testProcessTelegramUpdate_LinkSuccess() {
        TelegramLinkTokenPort.LinkTokenPayload payload = new TelegramLinkTokenPort.LinkTokenPayload(
                1L, "ROLE_ADMIN", "admin"
        );
        when(telegramLinkTokenPort.verifyAndConsumeToken("TOKEN123")).thenReturn(Optional.of(payload));

        NotificationIdentityPort.UserProfileSnapshot user = new NotificationIdentityPort.UserProfileSnapshot(
                1L, "admin", "admin@ticket.com", "Admin User", "0912345678", "ROLE_ADMIN", false
        );
        when(notificationIdentityPort.getUserProfile(1L)).thenReturn(Optional.of(user));
        when(telegramAccountLinkRepository.findByTelegramChatId(999888L)).thenReturn(Optional.empty());

        TelegramInboundUpdateDto update = new TelegramInboundUpdateDto(
                1001L, 999888L, "/link TOKEN123", "tg_admin", 999888L
        );

        service.execute(update);

        verify(telegramAccountLinkRepository).save(argThat(link ->
                link.getUserId().equals(1L) &&
                link.getTelegramChatId().equals(999888L) &&
                "ROLE_ADMIN".equals(link.getRole()) &&
                link.isActive()
        ));
        verify(telegramBotPort).sendMessage(eq(999888L), contains("Liên kết thành công"));
    }

    @Test
    @DisplayName("Process Telegram /ve with matching phone should return booking details")
    void testProcessTelegramUpdate_LookupSuccess() {
        NotificationBookingPort.BookingDetailsSnapshot booking = new NotificationBookingPort.BookingDetailsSnapshot(
                10L, "BKG_123456", 1L, 5L, "CONFIRMED", BigDecimal.valueOf(500000), "0912345678", LocalDateTime.now(), List.of("A01", "A02")
        );
        when(notificationBookingPort.getBookingDetailsByReferenceAndPhone("BKG_123456", "0912345678"))
                .thenReturn(Optional.of(booking));

        TelegramInboundUpdateDto update = new TelegramInboundUpdateDto(
                1002L, 999888L, "/ve BKG_123456 0912345678", "tg_user", 999888L
        );

        service.execute(update);

        verify(telegramBotPort).sendMessage(eq(999888L), contains("BKG_123456"));
    }

    @Test
    @DisplayName("PaymentConfirmedEvent should trigger Email, FCM push and Telegram alert")
    void testPaymentConfirmedNotificationFlow() {
        PaymentConfirmedEvent event = new PaymentConfirmedEvent(
                "evt-1",
                "PAY_001",
                "BKG_999",
                10L,
                1L,
                5L,
                "customer@example.com",
                "0912345678",
                "Nguyen Van A",
                BigDecimal.valueOf(350000),
                List.of("B01"),
                Instant.now()
        );

        when(notificationRepository.findByIdempotencyKey("email:pay:BKG_999")).thenReturn(Optional.empty());
        when(userDeviceTokenRepository.findByUserId(1L)).thenReturn(List.of(
                UserDeviceToken.builder().userId(1L).fcmToken("fcm-tok-1").deviceType(DeviceType.ANDROID).build()
        ));
        when(notificationRepository.findByIdempotencyKey("fcm:pay:BKG_999")).thenReturn(Optional.empty());

        service.execute(event);

        verify(emailSenderPort).sendETicketEmail(eq("customer@example.com"), contains("BKG_999"), anyMap(), eq("BKG_999"));
        verify(pushNotificationPort).sendMulticast(eq(List.of("fcm-tok-1")), contains("thành công"), anyString(), anyMap());
        verify(telegramBotPort).sendAlertToAdmins(contains("BKG_999"));
    }

    @Test
    @DisplayName("ReconciliationAlertEvent should send alert to Telegram Admins")
    void testReconciliationAlertFlow() {
        ReconciliationAlertEvent event = new ReconciliationAlertEvent(
                "evt-2",
                "PAY_REC_01",
                "BKG_EXP_01",
                "PAID_AFTER_BOOKING_EXPIRED",
                BigDecimal.valueOf(450000),
                Instant.now()
        );

        service.execute(event);

        verify(telegramBotPort).sendAlertToAdmins(contains("CẢNH BÁO ĐỐI SOÁT"));
    }

    @Test
    @DisplayName("BE-MED-04: Retry FAILED PAYMENT_SUCCESS email invokes sendETicketEmail with full template model & QR instead of plain sendHtmlEmail")
    void testRetryFailedPaymentSuccessEmail_ShouldInvokeSendETicketEmailWithMetadata() {
        Notification failedEmail = Notification.builder()
                .id(50L)
                .userId(1L)
                .recipient("customer@example.com")
                .channel(NotificationChannel.EMAIL)
                .type(NotificationType.PAYMENT_SUCCESS)
                .status(NotificationStatus.FAILED)
                .subject("Vé Điện Tử - Đặt vé thành công #BKG_RETRY_01")
                .content("Vé điện tử của bạn đã được xác nhận thanh toán.")
                .metadataJson("{\"bookingReference\":\"BKG_RETRY_01\",\"passengerName\":\"Nguyen Van A\",\"totalAmount\":\"450000\",\"seatNumbers\":\"01A, 01B\",\"customerPhone\":\"0912345678\",\"tripId\":\"88\"}")
                .idempotencyKey("email:pay:BKG_RETRY_01")
                .retryCount(1)
                .build();

        when(notificationRepository.findFailedNotificationsForRetry(eq(3), any(LocalDateTime.class), eq(20)))
                .thenReturn(List.of(failedEmail));
        when(notificationCatalogPort.getTripDetails(88L)).thenReturn(Optional.of(
                new NotificationCatalogPort.TripDetailsSnapshot(
                        88L, "TRIP-88", "Bến xe Miền Đông", "Bến xe Đà Lạt",
                        LocalDateTime.of(2026, 12, 20, 7, 30),
                        LocalDateTime.of(2026, 12, 20, 14, 30),
                        1L
                )
        ));

        int retried = service.execute(3, 20);

        assertEquals(1, retried);
        assertEquals(NotificationStatus.SENT, failedEmail.getStatus());
        verify(emailSenderPort).sendETicketEmail(
                eq("customer@example.com"),
                eq("Vé Điện Tử - Đặt vé thành công #BKG_RETRY_01"),
                argThat(model ->
                        "BKG_RETRY_01".equals(model.get("bookingReference")) &&
                        "Nguyen Van A".equals(model.get("passengerName")) &&
                        "01A, 01B".equals(model.get("seatNumbers")) &&
                        Long.valueOf(88L).equals(model.get("tripId")) &&
                        "Bến xe Miền Đông".equals(model.get("departureStation")) &&
                        "Bến xe Đà Lạt".equals(model.get("arrivalStation"))
                ),
                eq("BKG_RETRY_01")
        );
        verify(emailSenderPort, never()).sendHtmlEmail(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("BE-MED-04: Retry FAILED PAYMENT_SUCCESS email without metadataJson recovers booking & trip details via NotificationBookingPort")
    void testRetryFailedPaymentSuccessEmail_LegacyRowWithoutMetadata_ShouldRecoverViaBookingPort() {
        Notification legacyFailedEmail = Notification.builder()
                .id(51L)
                .userId(2L)
                .recipient("legacy@example.com")
                .channel(NotificationChannel.EMAIL)
                .type(NotificationType.PAYMENT_SUCCESS)
                .status(NotificationStatus.FAILED)
                .subject("Vé Điện Tử - Đặt vé thành công #BKG_LEGACY_99")
                .content("Vé điện tử của bạn đã được xác nhận thanh toán.")
                .metadataJson(null)
                .idempotencyKey("email:pay:BKG_LEGACY_99")
                .retryCount(1)
                .build();

        when(notificationRepository.findFailedNotificationsForRetry(eq(3), any(LocalDateTime.class), eq(20)))
                .thenReturn(List.of(legacyFailedEmail));
        when(notificationBookingPort.getBookingDetails("BKG_LEGACY_99")).thenReturn(Optional.of(
                new NotificationBookingPort.BookingDetailsSnapshot(
                        99L, "BKG_LEGACY_99", 2L, 77L, "CONFIRMED",
                        BigDecimal.valueOf(320000), "0988777666", LocalDateTime.now(), List.of("02A")
                )
        ));
        when(notificationIdentityPort.getUserProfile(2L)).thenReturn(Optional.of(
                new NotificationIdentityPort.UserProfileSnapshot(2L, "cust2", "legacy@example.com", "Tran Thi B", "0988777666", "ROLE_CUSTOMER", false)
        ));
        when(notificationCatalogPort.getTripDetails(77L)).thenReturn(Optional.empty());

        int retried = service.execute(3, 20);

        assertEquals(1, retried);
        verify(emailSenderPort).sendETicketEmail(
                eq("legacy@example.com"),
                eq("Vé Điện Tử - Đặt vé thành công #BKG_LEGACY_99"),
                argThat(model ->
                        "BKG_LEGACY_99".equals(model.get("bookingReference")) &&
                        "Tran Thi B".equals(model.get("passengerName")) &&
                        "02A".equals(model.get("seatNumbers")) &&
                        Long.valueOf(77L).equals(model.get("tripId"))
                ),
                eq("BKG_LEGACY_99")
        );
        verify(emailSenderPort, never()).sendHtmlEmail(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("BE-MED-04: Retry FAILED FCM_PUSH notification dispatches multicast push and cleans up invalid tokens")
    void testRetryFailedFcmPushNotification_ShouldSendMulticastAndCleanupInvalidTokens() {
        Notification failedFcm = Notification.builder()
                .id(52L)
                .userId(3L)
                .recipient("old-fcm-tok")
                .channel(NotificationChannel.FCM_PUSH)
                .type(NotificationType.PAYMENT_SUCCESS)
                .status(NotificationStatus.FAILED)
                .subject("Thanh toán thành công!")
                .content("Vé #BKG_FCM_01 của bạn đã được xác nhận.")
                .metadataJson("{\"bookingReference\":\"BKG_FCM_01\",\"type\":\"PAYMENT_SUCCESS\",\"title\":\"Thanh toán vé thành công!\",\"body\":\"Đơn vé #BKG_FCM_01 đã thanh toán.\"}")
                .idempotencyKey("fcm:pay:BKG_FCM_01")
                .retryCount(1)
                .build();

        when(notificationRepository.findFailedNotificationsForRetry(eq(3), any(LocalDateTime.class), eq(20)))
                .thenReturn(List.of(failedFcm));
        when(userDeviceTokenRepository.findByUserId(3L)).thenReturn(List.of(
                UserDeviceToken.builder().userId(3L).fcmToken("active-tok-1").deviceType(DeviceType.WEB).build(),
                UserDeviceToken.builder().userId(3L).fcmToken("stale-tok-2").deviceType(DeviceType.ANDROID).build()
        ));
        when(pushNotificationPort.sendMulticast(eq(List.of("active-tok-1", "stale-tok-2")), eq("Thanh toán vé thành công!"), eq("Đơn vé #BKG_FCM_01 đã thanh toán."), anyMap()))
                .thenReturn(List.of("stale-tok-2"));

        int retried = service.execute(3, 20);

        assertEquals(1, retried);
        assertEquals(NotificationStatus.SENT, failedFcm.getStatus());
        verify(userDeviceTokenRepository).deleteByFcmTokens(List.of("stale-tok-2"));
        verify(notificationRepository).save(failedFcm);
    }

    @Test
    @DisplayName("ADD-003: RetryFailedNotifications execute(maxRetries, batchSize) does not hold @Transactional across network I/O")
    void retryNotifications_shouldNotHoldClassOrMethodTransactionAcrossNetworkCalls() throws Exception {
        var method = NotificationCommandServiceImpl.class.getMethod("execute", int.class, int.class);
        assertNull(method.getAnnotation(org.springframework.transaction.annotation.Transactional.class),
                "execute(maxRetries, batchSize) must not hold a single DB transaction across SMTP/FCM network calls");
    }
}
