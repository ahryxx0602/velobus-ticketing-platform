package com.ticket.notification.domain.port;

import java.util.List;
import java.util.Map;

public interface TelegramBotPort {
    void sendMessage(Long chatId, String text);
    void sendAlertToAdmins(String alertText);
    void sendAlertToOperators(Long operatorId, String alertText);

    default void sendMessageWithInlineKeyboard(
            Long chatId,
            String text,
            List<List<Map<String, String>>> inlineKeyboard) {
        sendMessage(chatId, text);
    }

    default void answerCallbackQuery(String callbackQueryId) {
        // No-op by default for adapters/mocks without callback support
    }
}
