package com.ticket.notification.application.dto;

public record TelegramInboundUpdateDto(
        Long updateId,
        Long chatId,
        String messageText,
        String fromUsername,
        Long fromId,
        String callbackQueryId,
        String callbackData
) {
    public TelegramInboundUpdateDto(
            Long updateId,
            Long chatId,
            String messageText,
            String fromUsername,
            Long fromId
    ) {
        this(updateId, chatId, messageText, fromUsername, fromId, null, null);
    }
}
