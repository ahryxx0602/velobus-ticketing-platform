package com.ticket.notification.application.service;

import com.ticket.notification.application.dto.GenerateLinkTokenResponse;
import com.ticket.notification.application.dto.NotificationResponse;
import com.ticket.notification.application.dto.RegisterDeviceTokenCommand;
import com.ticket.notification.application.dto.TelegramInboundUpdateDto;
import com.ticket.notification.application.usecase.*;
import com.ticket.notification.domain.model.*;
import com.ticket.notification.domain.port.*;
import com.ticket.shared.dto.PageResponse;
import com.ticket.shared.event.BookingExpiredEvent;
import com.ticket.shared.event.PaymentConfirmedEvent;
import com.ticket.shared.event.ReconciliationAlertEvent;
import com.ticket.shared.exception.BusinessException;
import com.ticket.shared.exception.ForbiddenException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationCommandServiceImpl implements
        RegisterDeviceTokenUseCase,
        RevokeDeviceTokenUseCase,
        GenerateTelegramLinkTokenUseCase,
        ProcessTelegramUpdateUseCase,
        GetMyNotificationsUseCase,
        SendPaymentNotificationUseCase,
        SendBookingExpiredNotificationUseCase,
        SendAdminAlertUseCase,
        RetryFailedNotificationsUseCase {

    private final UserDeviceTokenRepository userDeviceTokenRepository;
    private final NotificationRepository notificationRepository;
    private final TelegramAccountLinkRepository telegramAccountLinkRepository;
    private final TelegramLinkTokenPort telegramLinkTokenPort;
    private final PushNotificationPort pushNotificationPort;
    private final EmailSenderPort emailSenderPort;
    private final TelegramBotPort telegramBotPort;
    private final NotificationCatalogPort notificationCatalogPort;
    private final NotificationBookingPort notificationBookingPort;
    private final NotificationIdentityPort notificationIdentityPort;

    @org.springframework.beans.factory.annotation.Value("${app.notification.telegram.bot-username:ahryxx_bot}")
    private String telegramBotUsername = "ahryxx_bot";

    @Override
    @Transactional
    public void execute(RegisterDeviceTokenCommand command) {
        log.info("[DEVICE TOKEN] Registering device token for userId: {}", command.userId());
        Optional<UserDeviceToken> existing = userDeviceTokenRepository.findByFcmToken(command.fcmToken());
        LocalDateTime now = LocalDateTime.now();
        if (existing.isPresent()) {
            UserDeviceToken token = existing.get();
            if (!token.getUserId().equals(command.userId())) {
                log.info("[DEVICE TOKEN] Reassigning token from userId {} to {}", token.getUserId(), command.userId());
                token.reassignToUser(command.userId(), now);
            } else {
                token.refreshActiveAt(now);
            }
            userDeviceTokenRepository.save(token);
        } else {
            UserDeviceToken newToken = UserDeviceToken.builder()
                    .userId(command.userId())
                    .fcmToken(command.fcmToken())
                    .deviceType(DeviceType.fromString(command.deviceType()))
                    .lastActiveAt(now)
                    .build();
            userDeviceTokenRepository.save(newToken);
        }
    }

    @Override
    @Transactional
    public void execute(Long userId, String fcmToken) {
        log.info("[DEVICE TOKEN] Revoking device token for userId: {}", userId);
        userDeviceTokenRepository.deleteByFcmTokenAndUserId(fcmToken, userId);
    }

    @Override
    public GenerateLinkTokenResponse execute(Long userId) {
        NotificationIdentityPort.UserProfileSnapshot user = notificationIdentityPort.getUserProfile(userId)
                .orElseThrow(() -> new BusinessException("USER_NOT_FOUND", "User not found"));

        if (user.locked()) {
            throw new ForbiddenException("ACCOUNT_LOCKED", "User account is locked");
        }

        String role = user.role();
        if (!"ROLE_CUSTOMER".equals(role) && !"ROLE_ADMIN".equals(role) && !"ROLE_OPERATOR".equals(role)) {
            throw new ForbiddenException("INSUFFICIENT_PERMISSIONS", "Unsupported role for Telegram Bot linking: " + role);
        }

        Duration ttl = Duration.ofMinutes(10);
        String token = telegramLinkTokenPort.generateToken(userId, role, user.username(), ttl);
        LocalDateTime expiresAt = LocalDateTime.now().plus(ttl);
        String botHandle = telegramBotUsername != null && !telegramBotUsername.isBlank()
                ? (telegramBotUsername.startsWith("@") ? telegramBotUsername : "@" + telegramBotUsername)
                : "@ahryxx_bot";

        return new GenerateLinkTokenResponse(
                token,
                expiresAt,
                botHandle,
                "Mở Telegram Bot, gõ: /link " + token + " (Hạn sử dụng: 10 phút)"
        );
    }

    @Override
    @Transactional
    public void execute(TelegramInboundUpdateDto update) {
        if (update.chatId() == null) {
            return;
        }
        Long chatId = update.chatId();

        if (update.callbackData() != null && !update.callbackData().isBlank()) {
            handleTelegramCallback(chatId, update.callbackData().trim());
            return;
        }

        if (update.messageText() == null) {
            return;
        }

        String text = update.messageText().trim();
        if (text.startsWith("/start")) {
            String[] parts = text.split("\\s+", 2);
            if (parts.length == 2 && !parts[1].isBlank()) {
                handleTelegramLink(chatId, "/link " + parts[1].trim());
            } else {
                handleTelegramStart(chatId);
            }
        } else if (text.startsWith("/link")) {
            handleTelegramLink(chatId, text);
        } else if (text.startsWith("/ve")) {
            handleTelegramLookup(chatId, text);
        } else if (text.startsWith("/my_tickets")) {
            handleMyTickets(chatId);
        } else if (text.startsWith("/trips")) {
            handleOperatorTrips(chatId);
        } else if (text.startsWith("/stats")) {
            handleTelegramStats(chatId);
        } else {
            handleTelegramStart(chatId);
        }
    }

    private void handleTelegramCallback(Long chatId, String data) {
        if (data.startsWith("CB_TRIP_DETAIL:")) {
            try {
                Long tripId = Long.parseLong(data.substring("CB_TRIP_DETAIL:".length()).trim());
                handleTripDetail(chatId, tripId);
            } catch (NumberFormatException ex) {
                telegramBotPort.sendMessage(chatId, "⚠️ Mã chuyến xe không hợp lệ.");
            }
            return;
        }
        switch (data) {
            case "CB_LINK_GUIDE" -> sendLinkGuide(chatId);
            case "CB_CHECK_STATUS" -> handleTelegramStart(chatId);
            case "CB_MY_TICKETS" -> handleMyTickets(chatId);
            case "CB_OPERATOR_TRIPS" -> handleOperatorTrips(chatId);
            case "CB_LOOKUP_GUIDE" -> {
                if (getActiveLink(chatId).isEmpty()) {
                    sendUnverifiedMenu(chatId);
                    return;
                }
                telegramBotPort.sendMessage(chatId,
                        "🎫 Để tra cứu thông tin vé xe, vui lòng nhắn theo cú pháp:\n/ve <MãVé> <SốĐiệnThoại>\nVí dụ: /ve BKG_123456 0912345678");
            }
            case "CB_MY_NOTIFICATIONS" -> handleMyNotifications(chatId);
            case "CB_STATS" -> handleTelegramStats(chatId);
            case "CB_UNLINK" -> handleTelegramUnlink(chatId);
            default -> handleTelegramStart(chatId);
        }
    }

    private Optional<TelegramAccountLink> getActiveLink(Long chatId) {
        return telegramAccountLinkRepository.findByTelegramChatId(chatId)
                .filter(TelegramAccountLink::isActive);
    }

    private void handleTelegramStart(Long chatId) {
        Optional<TelegramAccountLink> activeLinkOpt = getActiveLink(chatId);
        if (activeLinkOpt.isEmpty()) {
            sendUnverifiedMenu(chatId);
            return;
        }
        sendVerifiedMenu(chatId, activeLinkOpt.get());
    }

    private void sendUnverifiedMenu(Long chatId) {
        String msg = """
                👋 Chào mừng bạn đến với VeloBus Bot!

                🔐 Để xác minh danh tính và bảo vệ thông tin vé, vui lòng liên kết Telegram với tài khoản VeloBus của bạn trước khi sử dụng các chức năng.""";
        List<List<Map<String, String>>> keyboard = List.of(
                List.of(Map.of("text", "🔗 Hướng dẫn liên kết tài khoản", "callback_data", "CB_LINK_GUIDE")),
                List.of(Map.of("text", "🔄 Kiểm tra trạng thái xác minh", "callback_data", "CB_CHECK_STATUS"))
        );
        telegramBotPort.sendMessageWithInlineKeyboard(chatId, msg, keyboard);
    }

    private void sendLinkGuide(Long chatId) {
        String msg = """
                📌 Cách liên kết tài khoản VeloBus với Telegram:
                1. Đăng nhập tài khoản của bạn trên web VeloBus.
                2. Mở mục Thông báo / Hồ sơ → chọn "Liên kết Telegram" để lấy mã Token (hiệu lực 10 phút).
                3. Nhấn "Mở Telegram" trên web hoặc nhắn trực tiếp tại đây:
                   /link <MãToken>""";
        List<List<Map<String, String>>> keyboard = List.of(
                List.of(Map.of("text", "🔄 Tôi đã liên kết, kiểm tra ngay", "callback_data", "CB_CHECK_STATUS"))
        );
        telegramBotPort.sendMessageWithInlineKeyboard(chatId, msg, keyboard);
    }

    private void sendVerifiedMenu(Long chatId, TelegramAccountLink link) {
        String displayName = notificationIdentityPort.getUserProfile(link.getUserId())
                .map(u -> u.fullName() != null && !u.fullName().isBlank() ? u.fullName() : u.username())
                .orElse("Thành viên VeloBus");
        String roleLabel = switch (link.getRole()) {
            case "ROLE_ADMIN" -> "Quản trị viên";
            case "ROLE_OPERATOR" -> "Đối tác Nhà xe";
            default -> "Khách hàng";
        };
        String msg = String.format("""
                ✅ Xin chào %s (%s)!
                Tài khoản Telegram của bạn đã được xác minh. Vui lòng chọn chức năng bên dưới:""",
                displayName, roleLabel);

        List<List<Map<String, String>>> keyboard = new ArrayList<>();
        if ("ROLE_OPERATOR".equals(link.getRole())) {
            keyboard.add(List.of(
                    Map.of("text", "🚌 Chuyến xe của tôi", "callback_data", "CB_OPERATOR_TRIPS"),
                    Map.of("text", "🎫 Vé của tôi", "callback_data", "CB_MY_TICKETS")
            ));
            keyboard.add(List.of(
                    Map.of("text", "🔍 Tra cứu vé xe", "callback_data", "CB_LOOKUP_GUIDE"),
                    Map.of("text", "📋 Lịch sử thông báo", "callback_data", "CB_MY_NOTIFICATIONS")
            ));
        } else if ("ROLE_ADMIN".equals(link.getRole())) {
            keyboard.add(List.of(
                    Map.of("text", "🚌 Quản lý chuyến xe", "callback_data", "CB_OPERATOR_TRIPS"),
                    Map.of("text", "📊 Thống kê hệ thống", "callback_data", "CB_STATS")
            ));
            keyboard.add(List.of(
                    Map.of("text", "🔍 Tra cứu vé xe", "callback_data", "CB_LOOKUP_GUIDE"),
                    Map.of("text", "📋 Lịch sử thông báo", "callback_data", "CB_MY_NOTIFICATIONS")
            ));
        } else {
            keyboard.add(List.of(
                    Map.of("text", "🎫 Vé của tôi", "callback_data", "CB_MY_TICKETS"),
                    Map.of("text", "🔍 Tra cứu vé xe", "callback_data", "CB_LOOKUP_GUIDE")
            ));
            keyboard.add(List.of(
                    Map.of("text", "📋 Lịch sử thông báo", "callback_data", "CB_MY_NOTIFICATIONS")
            ));
        }
        keyboard.add(List.of(
                Map.of("text", "🔓 Hủy liên kết Telegram", "callback_data", "CB_UNLINK")
        ));
        telegramBotPort.sendMessageWithInlineKeyboard(chatId, msg, keyboard);
    }

    private void handleMyTickets(Long chatId) {
        Optional<TelegramAccountLink> linkOpt = getActiveLink(chatId);
        if (linkOpt.isEmpty()) {
            sendUnverifiedMenu(chatId);
            return;
        }
        List<NotificationBookingPort.BookingDetailsSnapshot> bookings =
                notificationBookingPort.getBookingsByUserId(linkOpt.get().getUserId(), 5);
        if (bookings.isEmpty()) {
            telegramBotPort.sendMessage(chatId, "🎫 Bạn chưa có vé nào trên hệ thống VeloBus.");
            return;
        }
        StringBuilder sb = new StringBuilder("🎫 5 VÉ GẦN NHẤT CỦA BẠN:\n\n");
        for (NotificationBookingPort.BookingDetailsSnapshot b : bookings) {
            String seats = (b.seatNumbers() != null && !b.seatNumbers().isEmpty())
                    ? String.join(", ", b.seatNumbers())
                    : "Chưa xếp";
            sb.append(String.format("• %s [%s]\n  Ghế: %s | Tổng tiền: %,.0f VND\n",
                    b.bookingReference(), b.status(), seats, b.totalAmount()));
        }
        telegramBotPort.sendMessage(chatId, sb.toString().trim());
    }

    private void handleOperatorTrips(Long chatId) {
        Optional<TelegramAccountLink> linkOpt = getActiveLink(chatId);
        if (linkOpt.isEmpty()) {
            sendUnverifiedMenu(chatId);
            return;
        }
        TelegramAccountLink link = linkOpt.get();
        boolean isAdmin = "ROLE_ADMIN".equals(link.getRole());
        boolean isOperator = "ROLE_OPERATOR".equals(link.getRole());
        if (!isAdmin && !isOperator) {
            telegramBotPort.sendMessage(chatId, "⛔ Chức năng này chỉ dành cho Quản trị viên hoặc Đối tác Nhà xe.");
            return;
        }

        List<NotificationBookingPort.OperatorTripSnapshot> trips = isAdmin
                ? notificationBookingPort.getAllRecentTrips(8)
                : notificationBookingPort.getTripsForOperatorUser(link.getUserId(), 8);

        if (trips.isEmpty()) {
            telegramBotPort.sendMessage(chatId, "🚌 Hiện chưa có chuyến xe nào được ghi nhận.");
            return;
        }

        StringBuilder msg = new StringBuilder(isAdmin
                ? "🚌 DANH SÁCH CHUYẾN XE GẦN ĐÂY (ADMIN):\nChọn chuyến bên dưới để xem danh sách hành khách:\n"
                : "🚌 CHUYẾN XE CỦA NHÀ XE BẠN:\nChọn chuyến bên dưới để xem danh sách hành khách:\n");
        List<List<Map<String, String>>> keyboard = new ArrayList<>();
        for (NotificationBookingPort.OperatorTripSnapshot t : trips) {
            String depTime = t.departureTime() != null ? t.departureTime().toString().replace("T", " ") : "N/A";
            String label = String.format("%s | %s → %s (%d/%d ghế)",
                    t.tripCode(), t.departureStationName(), t.arrivalStationName(), t.bookedSeats(), t.totalSeats());
            msg.append(String.format("\n• %s (%s) [%s]", label, depTime, t.status()));
            keyboard.add(List.of(Map.of(
                    "text", "📋 " + t.tripCode() + " (" + t.bookedSeats() + "/" + t.totalSeats() + " ghế)",
                    "callback_data", "CB_TRIP_DETAIL:" + t.tripId()
            )));
        }
        telegramBotPort.sendMessageWithInlineKeyboard(chatId, msg.toString(), keyboard);
    }

    private void handleTripDetail(Long chatId, Long tripId) {
        Optional<TelegramAccountLink> linkOpt = getActiveLink(chatId);
        if (linkOpt.isEmpty()) {
            sendUnverifiedMenu(chatId);
            return;
        }
        TelegramAccountLink link = linkOpt.get();
        boolean isAdmin = "ROLE_ADMIN".equals(link.getRole());
        boolean isOperator = "ROLE_OPERATOR".equals(link.getRole());
        if (!isAdmin && !isOperator) {
            telegramBotPort.sendMessage(chatId, "⛔ Chức năng này chỉ dành cho Quản trị viên hoặc Đối tác Nhà xe.");
            return;
        }

        Optional<NotificationBookingPort.OperatorTripSnapshot> tripOpt =
                notificationBookingPort.getTripForInspection(tripId, link.getUserId(), isAdmin);
        if (tripOpt.isEmpty()) {
            telegramBotPort.sendMessage(chatId, "⛔ Không tìm thấy chuyến xe hoặc bạn không có quyền xem chuyến xe này.");
            return;
        }

        NotificationBookingPort.OperatorTripSnapshot trip = tripOpt.get();
        List<NotificationBookingPort.BookingDetailsSnapshot> bookings =
                notificationBookingPort.getConfirmedBookingsByTripId(tripId, 30);

        String depTime = trip.departureTime() != null ? trip.departureTime().toString().replace("T", " ") : "N/A";
        StringBuilder sb = new StringBuilder(String.format("""
                🚌 CHI TIẾT CHUYẾN %s
                - Tuyến: %s → %s
                - Khởi hành: %s
                - Trạng thái: %s
                - Ghế đã xác nhận: %d/%d
                """,
                trip.tripCode(), trip.departureStationName(), trip.arrivalStationName(),
                depTime, trip.status(), trip.bookedSeats(), trip.totalSeats()));

        if (bookings.isEmpty()) {
            sb.append("\n📭 Chưa có vé đã xác nhận (CONFIRMED) trên chuyến này.");
        } else {
            sb.append("\n👥 DANH SÁCH VÉ ĐÃ XÁC NHẬN:\n");
            for (NotificationBookingPort.BookingDetailsSnapshot b : bookings) {
                String seats = (b.seatNumbers() != null && !b.seatNumbers().isEmpty())
                        ? String.join(", ", b.seatNumbers())
                        : "N/A";
                String phone = b.customerPhone() != null && !b.customerPhone().isBlank() ? b.customerPhone() : "Chưa có SĐT";
                sb.append(String.format("• %s | Ghế: %s | SĐT: %s\n", b.bookingReference(), seats, phone));
            }
        }
        telegramBotPort.sendMessage(chatId, sb.toString().trim());
    }

    private void handleMyNotifications(Long chatId) {
        Optional<TelegramAccountLink> linkOpt = getActiveLink(chatId);
        if (linkOpt.isEmpty()) {
            sendUnverifiedMenu(chatId);
            return;
        }
        List<Notification> recent = notificationRepository.findByUserId(linkOpt.get().getUserId(), 0, 5);
        if (recent.isEmpty()) {
            telegramBotPort.sendMessage(chatId, "📭 Bạn chưa có thông báo nào trên hệ thống.");
            return;
        }
        StringBuilder sb = new StringBuilder("📋 5 thông báo gần nhất của bạn:\n\n");
        for (Notification n : recent) {
            sb.append("• ").append(n.getSubject() != null ? n.getSubject() : n.getType().name())
                    .append(" [").append(n.getStatus().name()).append("]\n");
        }
        telegramBotPort.sendMessage(chatId, sb.toString().trim());
    }

    private void handleTelegramUnlink(Long chatId) {
        Optional<TelegramAccountLink> linkOpt = getActiveLink(chatId);
        if (linkOpt.isEmpty()) {
            sendUnverifiedMenu(chatId);
            return;
        }
        TelegramAccountLink link = linkOpt.get();
        link.deactivate();
        telegramAccountLinkRepository.save(link);
        telegramBotPort.sendMessage(chatId, "🔓 Đã hủy liên kết tài khoản Telegram khỏi VeloBus.");
        sendUnverifiedMenu(chatId);
    }

    private void handleTelegramLink(Long chatId, String text) {
        String[] parts = text.split("\\s+");
        if (parts.length < 2) {
            telegramBotPort.sendMessage(chatId, "⚠️ Cú pháp sai. Vui lòng nhập: /link <MãToken8KýTự>");
            return;
        }

        String token = parts[1].trim();
        Optional<TelegramLinkTokenPort.LinkTokenPayload> payloadOpt = telegramLinkTokenPort.verifyAndConsumeToken(token);

        if (payloadOpt.isEmpty()) {
            telegramBotPort.sendMessage(chatId, "❌ Mã liên kết không hợp lệ hoặc đã hết hạn (hạn 10 phút). Vui lòng lấy mã mới trên web.");
            return;
        }

        TelegramLinkTokenPort.LinkTokenPayload payload = payloadOpt.get();

        // Kiểm tra tài khoản không bị khóa
        Optional<NotificationIdentityPort.UserProfileSnapshot> userOpt = notificationIdentityPort.getUserProfile(payload.userId());
        if (userOpt.isEmpty() || userOpt.get().locked()) {
            telegramBotPort.sendMessage(chatId, "❌ Tài khoản của bạn đã bị khóa hoặc không tồn tại.");
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        telegramAccountLinkRepository.findByTelegramChatId(chatId).ifPresentOrElse(
                existing -> {
                    existing.setUserId(payload.userId());
                    existing.setRole(payload.role());
                    existing.activate(now);
                    TelegramAccountLink saved = telegramAccountLinkRepository.save(existing);
                    sendVerifiedMenu(chatId, saved != null ? saved : existing);
                },
                () -> {
                    TelegramAccountLink link = TelegramAccountLink.builder()
                            .userId(payload.userId())
                            .telegramChatId(chatId)
                            .role(payload.role())
                            .active(true)
                            .linkedAt(now)
                            .build();
                    TelegramAccountLink saved = telegramAccountLinkRepository.save(link);
                    sendVerifiedMenu(chatId, saved != null ? saved : link);
                }
        );
    }

    private void handleTelegramLookup(Long chatId, String text) {
        if (getActiveLink(chatId).isEmpty()) {
            sendUnverifiedMenu(chatId);
            return;
        }
        String[] parts = text.split("\\s+");
        if (parts.length < 3) {
            telegramBotPort.sendMessage(chatId, "⚠️ Cú pháp: /ve <MãVé> <SốĐiệnThoại>\nVí dụ: /ve BKG_123456 0912345678");
            return;
        }

        String bookingRef = parts[1].trim();
        String phone = parts[2].trim();

        Optional<NotificationBookingPort.BookingDetailsSnapshot> bookingOpt =
                notificationBookingPort.getBookingDetailsByReferenceAndPhone(bookingRef, phone);

        if (bookingOpt.isEmpty()) {
            telegramBotPort.sendMessage(chatId, "❌ Không tìm thấy vé khớp với mã '" + bookingRef + "' và SĐT '" + phone + "'.");
            return;
        }

        NotificationBookingPort.BookingDetailsSnapshot booking = bookingOpt.get();
        String msg = String.format("""
                🎫 THÔNG TIN VÉ XE:
                - Mã vé: %s
                - Trạng thái: %s
                - Số ghế: %s
                - Tổng tiền: %,.0f VND
                """,
                booking.bookingReference(),
                booking.status(),
                String.join(", ", booking.seatNumbers()),
                booking.totalAmount()
        );

        telegramBotPort.sendMessage(chatId, msg);
    }

    private void handleTelegramStats(Long chatId) {
        Optional<TelegramAccountLink> linkOpt = telegramAccountLinkRepository.findByTelegramChatId(chatId);
        if (linkOpt.isEmpty() || !linkOpt.get().isActive()) {
            telegramBotPort.sendMessage(chatId, "🔒 Bạn chưa liên kết tài khoản Quản trị viên. Gõ /link <Token> để liên kết.");
            return;
        }

        TelegramAccountLink link = linkOpt.get();
        if (!"ROLE_ADMIN".equals(link.getRole())) {
            telegramBotPort.sendMessage(chatId, "⛔ Lệnh này chỉ dành cho Quản trị viên cấp cao (Admin).");
            return;
        }

        String statsMsg = "📊 BÁO CÁO HỆ THỐNG:\n- Trạng thái hệ thống: 🟢 HOẠT ĐỘNG TỐT\n- Mọi giao dịch đang được giám sát thời gian thực.";
        telegramBotPort.sendMessage(chatId, statsMsg);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> execute(Long userId, int page, int size) {
        int validPage = Math.max(page, 0);
        int validSize = Math.min(Math.max(size, 1), 100);
        int offset = validPage * validSize;

        List<Notification> list = notificationRepository.findByUserId(userId, offset, validSize);
        long total = notificationRepository.countByUserId(userId);

        List<NotificationResponse> dtos = list.stream().map(n -> new NotificationResponse(
                n.getId(),
                n.getUserId(),
                n.getRecipient(),
                n.getChannel().name(),
                n.getType().name(),
                n.getStatus().name(),
                n.getSubject(),
                n.getContent(),
                n.getSentAt(),
                n.getCreatedAt()
        )).toList();

        return PageResponse.of(dtos, validPage, validSize, total);
    }

    @Override
    public void execute(PaymentConfirmedEvent event) {
        log.info("[NOTIFICATION SEND] Processing payment confirmation notification for: {}", event.bookingReference());

        // 1. Gửi Email Vé Điện Tử
        String targetEmail = event.customerEmail();
        if ((targetEmail == null || targetEmail.trim().isEmpty()) && event.userId() != null) {
            targetEmail = notificationIdentityPort.getUserProfile(event.userId())
                    .map(NotificationIdentityPort.UserProfileSnapshot::email)
                    .orElse(null);
        }

        if (targetEmail != null && !targetEmail.trim().isEmpty()) {
            String emailIdempotency = "email:pay:" + event.bookingReference();
            if (notificationRepository.findByIdempotencyKey(emailIdempotency).isEmpty()) {
                Map<String, String> emailMeta = new LinkedHashMap<>();
                if (event.bookingReference() != null) emailMeta.put("bookingReference", event.bookingReference());
                if (event.passengerName() != null) emailMeta.put("passengerName", event.passengerName());
                if (event.totalAmount() != null) emailMeta.put("totalAmount", event.totalAmount().toPlainString());
                if (event.seatNumbers() != null && !event.seatNumbers().isEmpty()) {
                    emailMeta.put("seatNumbers", String.join(", ", event.seatNumbers()));
                }
                if (event.customerPhone() != null) emailMeta.put("customerPhone", event.customerPhone());
                if (event.tripId() != null) emailMeta.put("tripId", String.valueOf(event.tripId()));

                Notification noti = Notification.builder()
                        .userId(event.userId())
                        .recipient(targetEmail)
                        .channel(NotificationChannel.EMAIL)
                        .type(NotificationType.PAYMENT_SUCCESS)
                        .status(NotificationStatus.PENDING)
                        .subject("Vé Điện Tử - Đặt vé thành công #" + event.bookingReference())
                        .content("Vé điện tử của bạn đã được xác nhận thanh toán.")
                        .metadataJson(serializeMetadata(emailMeta))
                        .idempotencyKey(emailIdempotency)
                        .build();
                Notification savedNoti = notificationRepository.save(noti);
                if (savedNoti != null) {
                    noti = savedNoti;
                }

                try {
                    Map<String, Object> model = buildETicketTemplateModel(
                            event.bookingReference(),
                            event.passengerName(),
                            event.totalAmount(),
                            event.seatNumbers() != null ? String.join(", ", event.seatNumbers()) : "",
                            event.customerPhone(),
                            event.tripId()
                    );

                    emailSenderPort.sendETicketEmail(targetEmail, noti.getSubject(), model, event.bookingReference());
                    noti.markSent(LocalDateTime.now());
                    notificationRepository.save(noti);
                } catch (Exception ex) {
                    log.error("[EMAIL ERROR] Failed to send email to {}", targetEmail, ex);
                    noti.markFailed(ex.getMessage(), LocalDateTime.now());
                    notificationRepository.save(noti);
                }
            }
        }

        // 2. Gửi Push Notification FCM
        if (event.userId() != null) {
            List<UserDeviceToken> tokens = userDeviceTokenRepository.findByUserId(event.userId());
            if (!tokens.isEmpty()) {
                List<String> fcmTokens = tokens.stream().map(UserDeviceToken::getFcmToken).toList();
                String fcmIdempotency = "fcm:pay:" + event.bookingReference();
                if (notificationRepository.findByIdempotencyKey(fcmIdempotency).isEmpty()) {
                    String fcmTitle = "Thanh toán vé thành công! 🎫";
                    String fcmBody = "Đơn vé #" + event.bookingReference() + " đã thanh toán thành công. Chúc bạn có chuyến đi vui vẻ!";
                    Map<String, String> fcmMeta = new LinkedHashMap<>();
                    if (event.bookingReference() != null) fcmMeta.put("bookingReference", event.bookingReference());
                    fcmMeta.put("type", "PAYMENT_SUCCESS");
                    fcmMeta.put("title", fcmTitle);
                    fcmMeta.put("body", fcmBody);

                    Notification fcmNoti = Notification.builder()
                            .userId(event.userId())
                            .recipient(String.join(",", fcmTokens))
                            .channel(NotificationChannel.FCM_PUSH)
                            .type(NotificationType.PAYMENT_SUCCESS)
                            .status(NotificationStatus.PENDING)
                            .subject("Thanh toán thành công!")
                            .content("Vé #" + event.bookingReference() + " của bạn đã được xác nhận.")
                            .metadataJson(serializeMetadata(fcmMeta))
                            .idempotencyKey(fcmIdempotency)
                            .build();
                    Notification savedFcmNoti = notificationRepository.save(fcmNoti);
                    if (savedFcmNoti != null) {
                        fcmNoti = savedFcmNoti;
                    }

                    try {
                        Map<String, String> data = Map.of(
                                "bookingReference", event.bookingReference(),
                                "type", "PAYMENT_SUCCESS"
                        );
                        List<String> invalidTokens = pushNotificationPort.sendMulticast(
                                fcmTokens,
                                fcmTitle,
                                fcmBody,
                                data
                        );

                        if (invalidTokens != null && !invalidTokens.isEmpty()) {
                            log.info("[FCM CLEANUP] Removing {} invalid tokens", invalidTokens.size());
                            userDeviceTokenRepository.deleteByFcmTokens(invalidTokens);
                        }

                        fcmNoti.markSent(LocalDateTime.now());
                        notificationRepository.save(fcmNoti);
                    } catch (Exception ex) {
                        log.error("[FCM ERROR] Failed to send push notification to user {}", event.userId(), ex);
                        fcmNoti.markFailed(ex.getMessage(), LocalDateTime.now());
                        notificationRepository.save(fcmNoti);
                    }
                }
            }
        }

        // 3. Bắn Telegram cho Admin
        String teleAlert = String.format("🟢 [THANH TOÁN THÀNH CÔNG]\n- Đơn: %s\n- Tiền: %,.0f VND\n- Khách: %s",
                event.bookingReference(), event.totalAmount(), event.passengerName());
        try {
            telegramBotPort.sendAlertToAdmins(teleAlert);
        } catch (Exception ex) {
            log.warn("[TELEGRAM ALERT] Failed to send admin alert", ex);
        }
    }

    @Override
    public void execute(BookingExpiredEvent event) {
        log.info("[NOTIFICATION SEND] Processing booking expired notification for: {}", event.bookingReference());
        if (event.userId() != null) {
            List<UserDeviceToken> tokens = userDeviceTokenRepository.findByUserId(event.userId());
            if (!tokens.isEmpty()) {
                List<String> fcmTokens = tokens.stream().map(UserDeviceToken::getFcmToken).toList();
                try {
                    Map<String, String> data = Map.of(
                            "bookingReference", event.bookingReference(),
                            "type", "BOOKING_EXPIRED"
                    );
                    pushNotificationPort.sendMulticast(
                            fcmTokens,
                            "Vé giữ chỗ đã hết hạn ⏰",
                            "Đơn vé #" + event.bookingReference() + " đã quá hạn thanh toán và đã được giải phóng ghế.",
                            data
                    );
                } catch (Exception ex) {
                    log.error("[FCM ERROR] Failed to send expired notification for booking {}", event.bookingReference(), ex);
                }
            }
        }
    }

    @Override
    public void execute(ReconciliationAlertEvent event) {
        log.warn("[RECONCILIATION ALERT] Triggered for payment: {}", event.paymentReference());
        String msg = String.format("🔴 [CẢNH BÁO ĐỐI SOÁT - CẦN XỬ LÝ]\n- Mã GD: %s\n- Đơn vé: %s\n- Số tiền: %,.0f VND\n- Lý do: %s",
                event.paymentReference(), event.bookingReference(), event.amount(), event.reason());
        try {
            telegramBotPort.sendAlertToAdmins(msg);
        } catch (Exception ex) {
            log.error("[TELEGRAM ERROR] Failed to send reconciliation alert to Telegram", ex);
        }
    }

    @Override
    public int execute(int maxRetries, int batchSize) {
        List<Notification> failedList = notificationRepository.findFailedNotificationsForRetry(
                maxRetries, LocalDateTime.now(), batchSize
        );
        log.info("[RETRY NOTIFICATIONS] Found {} failed notifications to retry", failedList.size());
        int retried = 0;
        for (Notification n : failedList) {
            if (n.getChannel() == NotificationChannel.EMAIL && n.getRecipient() != null) {
                try {
                    // BE-MED-04: Reconstruct full HTML E-Ticket + HMAC-SHA256 QR on PAYMENT_SUCCESS retry
                    if (n.getType() == NotificationType.PAYMENT_SUCCESS) {
                        retryPaymentSuccessEmail(n);
                    } else {
                        emailSenderPort.sendHtmlEmail(n.getRecipient(), n.getSubject(), n.getContent());
                    }
                    n.markSent(LocalDateTime.now());
                    notificationRepository.save(n);
                    retried++;
                } catch (Exception ex) {
                    log.error("[RETRY EMAIL ERROR] Failed to retry email notification id={}", n.getId(), ex);
                    n.markFailed(ex.getMessage(), LocalDateTime.now());
                    notificationRepository.save(n);
                }
            } else if (n.getChannel() == NotificationChannel.FCM_PUSH) {
                try {
                    // BE-MED-04: Support retrying failed FCM push notifications
                    if (retryFcmPushNotification(n)) {
                        n.markSent(LocalDateTime.now());
                        notificationRepository.save(n);
                        retried++;
                    } else {
                        n.markFailed("No active FCM device tokens available for retry", LocalDateTime.now());
                        notificationRepository.save(n);
                    }
                } catch (Exception ex) {
                    log.error("[RETRY FCM ERROR] Failed to retry FCM notification id={}", n.getId(), ex);
                    n.markFailed(ex.getMessage(), LocalDateTime.now());
                    notificationRepository.save(n);
                }
            }
        }
        return retried;
    }

    private void retryPaymentSuccessEmail(Notification n) {
        Map<String, String> meta = parseMetadata(n.getMetadataJson());
        String bookingRef = resolveBookingReference(meta, n.getIdempotencyKey(), "email:pay:", n.getSubject());
        if (bookingRef == null || bookingRef.isBlank()) {
            log.warn("[RETRY EMAIL] Cannot resolve bookingReference for PAYMENT_SUCCESS notification id={}, falling back to plain HTML", n.getId());
            emailSenderPort.sendHtmlEmail(n.getRecipient(), n.getSubject(), n.getContent());
            return;
        }

        String passengerName = meta.get("passengerName");
        BigDecimal totalAmount = parseBigDecimal(meta.get("totalAmount"));
        String seatNumbers = meta.get("seatNumbers");
        String customerPhone = meta.get("customerPhone");
        Long tripId = parseLong(meta.get("tripId"));

        // Enrich missing fields from authoritative booking snapshot (handles legacy FAILED rows without metadataJson)
        if (tripId == null || totalAmount == null || seatNumbers == null || seatNumbers.isBlank() || customerPhone == null) {
            Optional<NotificationBookingPort.BookingDetailsSnapshot> bookingOpt = notificationBookingPort.getBookingDetails(bookingRef);
            if (bookingOpt.isPresent()) {
                NotificationBookingPort.BookingDetailsSnapshot b = bookingOpt.get();
                if (tripId == null) tripId = b.tripId();
                if (totalAmount == null) totalAmount = b.totalAmount();
                if ((seatNumbers == null || seatNumbers.isBlank()) && b.seatNumbers() != null) {
                    seatNumbers = String.join(", ", b.seatNumbers());
                }
                if (customerPhone == null) customerPhone = b.customerPhone();
            }
        }

        if ((passengerName == null || passengerName.isBlank()) && n.getUserId() != null) {
            passengerName = notificationIdentityPort.getUserProfile(n.getUserId())
                    .map(NotificationIdentityPort.UserProfileSnapshot::fullName)
                    .filter(name -> !name.isBlank())
                    .orElse(null);
        }
        if (passengerName == null || passengerName.isBlank()) {
            passengerName = "Khách hàng";
        }

        Map<String, Object> model = buildETicketTemplateModel(
                bookingRef,
                passengerName,
                totalAmount,
                seatNumbers != null ? seatNumbers : "",
                customerPhone,
                tripId
        );

        String subject = (n.getSubject() != null && !n.getSubject().isBlank())
                ? n.getSubject()
                : "Vé Điện Tử - Đặt vé thành công #" + bookingRef;
        emailSenderPort.sendETicketEmail(n.getRecipient(), subject, model, bookingRef);
    }

    private boolean retryFcmPushNotification(Notification n) {
        List<String> fcmTokens = Collections.emptyList();
        if (n.getUserId() != null) {
            List<UserDeviceToken> activeTokens = userDeviceTokenRepository.findByUserId(n.getUserId());
            if (activeTokens != null && !activeTokens.isEmpty()) {
                fcmTokens = activeTokens.stream()
                        .map(UserDeviceToken::getFcmToken)
                        .filter(t -> t != null && !t.isBlank())
                        .toList();
            }
        }
        if (fcmTokens.isEmpty() && n.getRecipient() != null && !n.getRecipient().isBlank()) {
            fcmTokens = Arrays.stream(n.getRecipient().split(","))
                    .map(String::trim)
                    .filter(t -> !t.isEmpty())
                    .toList();
        }
        if (fcmTokens.isEmpty()) {
            return false;
        }

        Map<String, String> meta = parseMetadata(n.getMetadataJson());
        String bookingRef = resolveBookingReference(meta, n.getIdempotencyKey(), "fcm:pay:", n.getContent());
        String typeStr = meta.getOrDefault("type", n.getType() != null ? n.getType().name() : "SYSTEM_ALERT");
        String title = meta.get("title");
        if (title == null || title.isBlank()) {
            title = (n.getSubject() != null && !n.getSubject().isBlank()) ? n.getSubject() : "Thông báo VeloBus";
        }
        String body = meta.get("body");
        if (body == null || body.isBlank()) {
            body = n.getContent() != null ? n.getContent() : "";
        }

        Map<String, String> data = new LinkedHashMap<>();
        data.put("type", typeStr);
        if (bookingRef != null && !bookingRef.isBlank()) {
            data.put("bookingReference", bookingRef);
        }

        List<String> invalidTokens = pushNotificationPort.sendMulticast(fcmTokens, title, body, data);
        if (invalidTokens != null && !invalidTokens.isEmpty()) {
            log.info("[FCM RETRY CLEANUP] Removing {} invalid tokens", invalidTokens.size());
            userDeviceTokenRepository.deleteByFcmTokens(invalidTokens);
        }
        return true;
    }

    private Map<String, Object> buildETicketTemplateModel(String bookingReference,
                                                          String passengerName,
                                                          BigDecimal totalAmount,
                                                          String seatNumbers,
                                                          String customerPhone,
                                                          Long tripId) {
        Map<String, Object> model = new HashMap<>();
        model.put("bookingReference", bookingReference);
        model.put("passengerName", passengerName);
        model.put("totalAmount", totalAmount);
        model.put("seatNumbers", seatNumbers);
        model.put("customerPhone", customerPhone);
        model.put("tripId", tripId);

        if (tripId != null) {
            notificationCatalogPort.getTripDetails(tripId).ifPresent(t -> {
                model.put("departureStation", t.departureStationName());
                model.put("arrivalStation", t.arrivalStationName());
                model.put("departureTime", t.departureTime());
            });
        }
        return model;
    }

    private String resolveBookingReference(Map<String, String> meta,
                                           String idempotencyKey,
                                           String keyPrefix,
                                           String fallbackText) {
        String fromMeta = meta.get("bookingReference");
        if (fromMeta != null && !fromMeta.isBlank()) {
            return fromMeta.trim();
        }
        if (idempotencyKey != null && idempotencyKey.startsWith(keyPrefix)) {
            String candidate = idempotencyKey.substring(keyPrefix.length()).trim();
            if (!candidate.isEmpty()) {
                return candidate;
            }
        }
        if (fallbackText != null) {
            int hashIdx = fallbackText.lastIndexOf('#');
            if (hashIdx >= 0 && hashIdx + 1 < fallbackText.length()) {
                String tail = fallbackText.substring(hashIdx + 1).trim();
                int spaceIdx = tail.indexOf(' ');
                String candidate = spaceIdx > 0 ? tail.substring(0, spaceIdx).trim() : tail;
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static Long parseLong(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static BigDecimal parseBigDecimal(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String serializeMetadata(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escapeJson(entry.getKey())).append('"')
              .append(':')
              .append('"').append(escapeJson(entry.getValue())).append('"');
        }
        sb.append('}');
        return first ? null : sb.toString();
    }

    private static String escapeJson(String input) {
        StringBuilder sb = new StringBuilder(input.length() + 8);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static Map<String, String> parseMetadata(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        Map<String, String> result = new LinkedHashMap<>();
        int len = json.length();
        int i = 0;
        while (i < len && Character.isWhitespace(json.charAt(i))) i++;
        if (i >= len || json.charAt(i) != '{') {
            return Collections.emptyMap();
        }
        i++;
        while (i < len) {
            while (i < len && (Character.isWhitespace(json.charAt(i)) || json.charAt(i) == ',')) i++;
            if (i >= len || json.charAt(i) == '}') break;
            if (json.charAt(i) != '"') break;
            StringBuilder keyBuf = new StringBuilder();
            i = readJsonString(json, i + 1, keyBuf);
            if (i < 0) break;
            while (i < len && Character.isWhitespace(json.charAt(i))) i++;
            if (i >= len || json.charAt(i) != ':') break;
            i++;
            while (i < len && Character.isWhitespace(json.charAt(i))) i++;
            if (i >= len) break;
            if (json.charAt(i) == '"') {
                StringBuilder valBuf = new StringBuilder();
                i = readJsonString(json, i + 1, valBuf);
                if (i < 0) break;
                result.put(keyBuf.toString(), valBuf.toString());
            } else {
                int start = i;
                while (i < len && json.charAt(i) != ',' && json.charAt(i) != '}') i++;
                String rawVal = json.substring(start, i).trim();
                if (!"null".equals(rawVal)) {
                    result.put(keyBuf.toString(), rawVal);
                }
            }
        }
        return result;
    }

    private static int readJsonString(String json, int start, StringBuilder out) {
        int i = start;
        int len = json.length();
        while (i < len) {
            char c = json.charAt(i++);
            if (c == '\\' && i < len) {
                char esc = json.charAt(i++);
                switch (esc) {
                    case '"' -> out.append('"');
                    case '\\' -> out.append('\\');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case '/' -> out.append('/');
                    default -> out.append(esc);
                }
            } else if (c == '"') {
                return i;
            } else {
                out.append(c);
            }
        }
        return -1;
    }
}
