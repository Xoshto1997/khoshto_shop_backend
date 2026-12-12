package com.example.ecommerce_project.service;

import com.example.ecommerce_project.model.Order;
import com.example.ecommerce_project.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderLabelPrintListener {

    private final OrderRepository orderRepository;
    private final OrderLabelPdfService orderLabelPdfService;
    private final PrintNodeService printNodeService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void printOrderLabel(OrderReadyForPrintingEvent event) {
        try {
            Order order = orderRepository.findWithOrderItemsById(event.orderId())
                    .orElseThrow(() -> new IllegalStateException("Order not found: " + event.orderId()));

            if (Boolean.TRUE.equals(order.getLabelPrinted())) {
                log.info("Skipping label print for order {} because it is already printed", order.getId());
                return;
            }

            byte[] pdfBytes = orderLabelPdfService.generate(order);

            String printJobId = printNodeService.printPdf(
                    "Order #" + order.getId(),
                    pdfBytes
            );

            int updatedRows = orderRepository.markLabelPrinted(
                    order.getId(),
                    LocalDateTime.now(),
                    printJobId
            );

            if (updatedRows == 0) {
                log.info("Order {} label was already marked as printed", order.getId());
                return;
            }

            log.info("Printed label for order {}. PrintNode job: {}", order.getId(), printJobId);
        } catch (Exception exception) {
            log.error(
                    "Failed to print label for order {}. Order checkout flow was not affected.",
                    event.orderId(),
                    exception
            );
        }
    }
}