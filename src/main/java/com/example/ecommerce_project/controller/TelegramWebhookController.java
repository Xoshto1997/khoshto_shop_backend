package com.example.ecommerce_project.controller;

import com.example.ecommerce_project.constants.OrderStatus;
import com.example.ecommerce_project.constants.PaymentStatus;
import com.example.ecommerce_project.model.Order;
import com.example.ecommerce_project.repository.OrderRepository;
import com.example.ecommerce_project.service.OrderLabelPrintService;
import com.example.ecommerce_project.service.TelegramOrderNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/webhooks/telegram")
@RequiredArgsConstructor
public class TelegramWebhookController {

    private final OrderRepository orderRepository;
    private final OrderLabelPrintService orderLabelPrintService;
    private final TelegramOrderNotificationService telegramService;

    @Value("${telegram.bot.admin-chat-id:}")
    private String adminChatId;

    @Value("${telegram.bot.webhook-secret:}")
    private String webhookSecret;

    @Value("${telegram.bot.auto-print-on-paid:true}")
    private boolean autoPrintOnPaid;

    @PostMapping
    @Transactional
    public ResponseEntity<String> onUpdate(
            @RequestHeader(value = "X-Telegram-Bot-Api-Secret-Token", required = false) String secretHeader,
            @RequestBody Map<String, Object> update
    ) {
        if (webhookSecret != null && !webhookSecret.isBlank()
                && !webhookSecret.equals(secretHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid secret");
        }

        Object cbObj = update.get("callback_query");
        if (!(cbObj instanceof Map<?, ?> callback)) {
            return ResponseEntity.ok("ignored");
        }

        String callbackId = String.valueOf(callback.get("id"));
        String data = String.valueOf(callback.get("data"));

        Map<?, ?> message = (Map<?, ?>) callback.get("message");
        Map<?, ?> chat = message != null ? (Map<?, ?>) message.get("chat") : null;
        String chatId = chat != null ? String.valueOf(chat.get("id")) : "";
        Long chatIdLong = chat != null ? Long.valueOf(String.valueOf(chat.get("id"))) : null;
        Long messageId = message != null ? Long.valueOf(String.valueOf(message.get("message_id"))) : null;

        if (!adminChatId.isBlank() && !adminChatId.equals(chatId)) {
            telegramService.answerCallback(callbackId, "უფლება არ გაქვთ");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Forbidden chat");
        }

        String[] parts = data.split(":", 2);
        if (parts.length != 2) {
            telegramService.answerCallback(callbackId, "უცნობი ბრძანება");
            return ResponseEntity.ok("ok");
        }

        String action = parts[0];
        Long orderId;
        try {
            orderId = Long.valueOf(parts[1]);
        } catch (NumberFormatException ex) {
            telegramService.answerCallback(callbackId, "არასწორი შეკვეთის ID");
            return ResponseEntity.ok("ok");
        }

        Order order = orderRepository.findById(orderId).orElse(null);
        if (order == null) {
            telegramService.answerCallback(callbackId, "შეკვეთა ვერ მოიძებნა");
            return ResponseEntity.ok("ok");
        }

        switch (action) {
            case "pay" -> {
                boolean alreadyPaid = order.getPaymentStatus() == PaymentStatus.PAID;
                order.setPaymentStatus(PaymentStatus.PAID);
                if (order.getStatus() != OrderStatus.CANCELLED) {
                    order.setStatus(OrderStatus.PAID);
                }
                orderRepository.save(order);

                telegramService.answerCallback(
                        callbackId,
                        alreadyPaid ? "უკვე დადასტურებულია ✅" : "გადახდა დადასტურდა ✅"
                );
                telegramService.editMessageText(
                        chatIdLong,
                        messageId,
                        "✅ შეკვეთა #" + orderId + " — გადახდა დადასტურებულია (PAID)"
                );

                if (autoPrintOnPaid && !alreadyPaid) {
                    orderLabelPrintService.printOrderLabel(orderId, false);
                }
            }
            case "cancel" -> {
                order.setPaymentStatus(PaymentStatus.CANCELLED);
                order.setStatus(OrderStatus.CANCELLED);
                orderRepository.save(order);

                telegramService.answerCallback(callbackId, "შეკვეთა გაუქმდა ❌");
                telegramService.editMessageText(
                        chatIdLong,
                        messageId,
                        "❌ შეკვეთა #" + orderId + " — გაუქმებულია (CANCELLED)"
                );
            }
            case "print" -> {
                orderLabelPrintService.printOrderLabel(orderId, true);
                telegramService.answerCallback(callbackId, "ბეჭდვა გაიგზავნა 🖨️");
            }
            default -> telegramService.answerCallback(callbackId, "უცნობი მოქმედება");
        }

        return ResponseEntity.ok("ok");
    }
}