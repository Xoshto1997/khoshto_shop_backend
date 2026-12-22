package com.example.ecommerce_project.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderLabelPrintListener {

    private final OrderLabelPrintService orderLabelPrintService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderReadyForPrinting(OrderReadyForPrintingEvent event) {
        orderLabelPrintService.printOrderLabel(event.orderId(), false);
    }
}