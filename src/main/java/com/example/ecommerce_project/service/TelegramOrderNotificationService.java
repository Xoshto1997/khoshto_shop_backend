package com.example.ecommerce_project.service;

import com.example.ecommerce_project.model.Order;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class TelegramOrderNotificationService {

    private final RestClient restClient;
    private final boolean enabled;
    private final String botToken;
    private final String adminChatId;

    public TelegramOrderNotificationService(
            @Value("${telegram.bot.enabled:false}") boolean enabled,
            @Value("${telegram.bot.token:}") String botToken,
            @Value("${telegram.bot.admin-chat-id:}") String adminChatId
    ) {
        this.enabled = enabled;
        this.botToken = botToken;
        this.adminChatId = adminChatId;
        this.restClient = RestClient.builder()
                .baseUrl("https://api.telegram.org")
                .build();
    }

    public boolean isConfigured() {
        return enabled && botToken != null && !botToken.isBlank()
                && adminChatId != null && !adminChatId.isBlank();
    }

    public void sendOrderPaymentPrompt(Order order) {
        if (!isConfigured() || order == null) {
            return;
        }

        String text = """
                🛒 ახალი შეკვეთა #%d
                👤 %s | 📞 %s
                💳 გადახდა: %s (%s)
                💰 თანხა: %s GEL
                📍 %s, %s
                """.formatted(
                order.getId(),
                safe(order.getCustomerName()),
                safe(order.getPhoneNumber()),
                order.getPaymentMethod(),
                order.getPaymentStatus(),
                order.getTotalAmount(),
                safe(order.getCity()),
                safe(order.getAddress())
        );

        Map<String, Object> replyMarkup = Map.of(
                "inline_keyboard", List.of(
                        List.of(
                                Map.of("text", "✅ ჩარიცხვა დადასტურდა", "callback_data", "pay:" + order.getId()),
                                Map.of("text", "❌ გაუქმება", "callback_data", "cancel:" + order.getId())
                        ),
                        List.of(
                                Map.of("text", "🖨️ Label ბეჭდვა", "callback_data", "print:" + order.getId())
                        )
                )
        );

        post("sendMessage", Map.of(
                "chat_id", adminChatId,
                "text", text,
                "reply_markup", replyMarkup
        ));
    }

    public void answerCallback(String callbackQueryId, String text) {
        if (!isConfigured() || callbackQueryId == null || callbackQueryId.isBlank()) {
            return;
        }
        post("answerCallbackQuery", Map.of(
                "callback_query_id", callbackQueryId,
                "text", text,
                "show_alert", false
        ));
    }

    public void editMessageText(Long chatId, Long messageId, String text) {
        if (!isConfigured() || chatId == null || messageId == null) {
            return;
        }
        post("editMessageText", Map.of(
                "chat_id", chatId,
                "message_id", messageId,
                "text", text
        ));
    }

    private void post(String method, Map<String, Object> body) {
        try {
            restClient.post()
                    .uri("/bot{token}/{method}", botToken, method)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Telegram API call {} failed: {}", method, ex.getMessage());
        }
    }

    private String safe(String v) {
        return v == null ? "" : v.trim();
    }
}