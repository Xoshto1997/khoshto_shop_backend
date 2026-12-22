package com.example.ecommerce_project.listener;

import com.example.ecommerce_project.constants.PaymentMethod;
import com.example.ecommerce_project.event.OrderCreatedEvent;
import com.example.ecommerce_project.repository.OrderRepository;
import com.example.ecommerce_project.service.TelegramOrderNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class OrderTelegramNotificationListener {

    private final OrderRepository orderRepository;
    private final TelegramOrderNotificationService telegramOrderNotificationService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderCreated(OrderCreatedEvent event) {
        orderRepository.findById(event.orderId())
                .filter(order -> order.getPaymentMethod() == PaymentMethod.BANK_TRANSFER)
                .ifPresent(telegramOrderNotificationService::sendOrderPaymentPrompt);
    }
}