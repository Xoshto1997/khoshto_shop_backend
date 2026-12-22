package com.example.ecommerce_project.service;

import com.example.ecommerce_project.constants.LabelPrintStatus;
import com.example.ecommerce_project.constants.PaymentMethod;
import com.example.ecommerce_project.constants.PaymentStatus;
import com.example.ecommerce_project.model.Order;
import com.example.ecommerce_project.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderLabelPrintService {

    private final OrderRepository orderRepository;
    private final OrderLabelPdfService orderLabelPdfService;
    private final PrintNodeService printNodeService;

    public void printOrderLabel(Long orderId, boolean forceReprint) {
        String jobId = null;
        try {
            Order order = orderRepository.findWithOrderItemsById(orderId)
                    .orElseThrow(() -> new IllegalStateException("Order not found: " + orderId));

            if (!forceReprint && order.getLabelPrintStatus() == LabelPrintStatus.PRINTED) {
                log.info("Skipping label print for order {} because it is already PRINTED", orderId);
                return;
            }

            String paymentSummary = buildPaymentSummary(order);
            String printTitle = "Order #" + order.getId() + " | " + paymentSummary;

            byte[] pdfBytes = orderLabelPdfService.generate(order);

            jobId = printNodeService.printPdf(printTitle, pdfBytes);

            if (jobId == null || jobId.isBlank()) {
                throw new IllegalStateException("PrintNode returned empty jobId for order " + orderId);
            }

            int updated = orderRepository.markLabelSentToPrinter(
                    order.getId(),
                    LabelPrintStatus.SENT_TO_PRINTER,
                    jobId,
                    LocalDateTime.now(),
                    forceReprint
            );

            if (updated == 0) {
                log.info("Order {} was not updated to SENT_TO_PRINTER (already PRINTED)", orderId);
                return;
            }

            log.info("Sent label to PrintNode for order {} ({}). jobId={}", orderId, paymentSummary, jobId);
        } catch (Exception ex) {
            String message = truncateError(ex.getMessage(), 950);
            orderRepository.markLabelPrintFailed(orderId, message);
            log.error("Failed to print label for order {} (jobId={})", orderId, jobId, ex);
        }
    }

    private String buildPaymentSummary(Order order) {
        PaymentMethod method = order.getPaymentMethod();
        String methodName = method != null ? method.name() : "UNKNOWN";

        if (method != PaymentMethod.BANK_TRANSFER) {
            String amount = order.getTotalAmount() != null ? order.getTotalAmount() + " GEL" : "";
            return "გადასახდელია (" + methodName + (amount.isBlank() ? "" : " " + amount) + ")";
        }

        if (order.getPaymentStatus() == PaymentStatus.PAID) {
            return "გადახდილია (BANK_TRANSFER)";
        }

        return "PENDING (BANK_TRANSFER)";
    }

    @Scheduled(fixedDelay = 60000L)
    public void syncSentPrintJobs() {
        List<Order> pendingOrders = orderRepository
                .findTop50ByLabelPrintStatusAndLabelPrintJobIdIsNotNullOrderByLabelPrintSentAtAsc(
                        LabelPrintStatus.SENT_TO_PRINTER
                );

        for (Order order : pendingOrders) {
            String jobId = order.getLabelPrintJobId();
            try {
                String state = printNodeService.getJobState(jobId); // "done", "error", "expired", etc.
                if ("done".equalsIgnoreCase(state)) {
                    orderRepository.markLabelPrintedConfirmed(order.getId(), LocalDateTime.now());
                    log.info("Confirmed PRINTED for order {} (jobId={})", order.getId(), jobId);
                } else if ("error".equalsIgnoreCase(state) || "expired".equalsIgnoreCase(state)) {
                    orderRepository.markLabelPrintFailed(order.getId(), "PrintNode job state: " + state);
                    log.warn("PrintNode job {} for order {} ended with state={}", jobId, order.getId(), state);
                }
            } catch (Exception ex) {
                log.warn("Could not check PrintNode job {} for order {}", jobId, order.getId(), ex);
            }
        }
    }

    private String truncateError(String message, int maxLen) {
        if (message == null || message.isBlank()) {
            return "Unknown printing error";
        }
        return message.length() <= maxLen ? message : message.substring(0, maxLen);
    }
}