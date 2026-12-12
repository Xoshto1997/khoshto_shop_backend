package com.example.ecommerce_project.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

@Service
public class PrintNodeService {

    private final RestClient restClient;
    private final long defaultPrinterId;

    public PrintNodeService(
            @Value("${printnode.base-url}") String baseUrl,
            @Value("${printnode.api-key}") String apiKey,
            @Value("${printnode.printer-id}") long defaultPrinterId
    ) {
        String auth = Base64.getEncoder()
                .encodeToString((apiKey + ":").getBytes(StandardCharsets.UTF_8));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Basic " + auth)
                .build();
        this.defaultPrinterId = defaultPrinterId;
    }

    public String printPdf(String title, byte[] pdfBytes) {
        String base64Pdf = Base64.getEncoder().encodeToString(pdfBytes);

        Map<String, Object> payload = Map.of(
                "printerId", defaultPrinterId,
                "title", title,
                "contentType", "pdf_base64",
                "content", base64Pdf,
                "source", "ecommerce-project"
        );

        return restClient.post()
                .uri("/printjobs")
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(String.class);
    }
}