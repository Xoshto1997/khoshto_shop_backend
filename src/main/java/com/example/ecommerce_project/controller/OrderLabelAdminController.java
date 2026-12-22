package com.example.ecommerce_project.controller;

import com.example.ecommerce_project.model.Order;
import com.example.ecommerce_project.repository.OrderRepository;
import com.example.ecommerce_project.service.OrderLabelPdfService;
import com.example.ecommerce_project.service.OrderLabelPrintService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class OrderLabelAdminController {

    private final OrderRepository orderRepository;
    private final OrderLabelPdfService orderLabelPdfService;
    private final OrderLabelPrintService orderLabelPrintService;

    @GetMapping("/{id}/label.pdf")
    public ResponseEntity<byte[]> previewLabel(@PathVariable Long id) {
        Order order = orderRepository.findWithOrderItemsById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found: " + id));

        byte[] pdfBytes = orderLabelPdfService.generate(order);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"order-" + id + "-label.pdf\"")
                .body(pdfBytes);
    }

    @PostMapping("/{id}/reprint-label")
    public ResponseEntity<String> reprintLabel(@PathVariable Long id) {
        if (!orderRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found: " + id);
        }

        orderLabelPrintService.printOrderLabel(id, true);
        return ResponseEntity.ok("Reprint triggered for order " + id);
    }
}