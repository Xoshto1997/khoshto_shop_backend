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

        Map<String, Object> options = Map.of(
                "dpi", "203",
                "fit_to_page", false
        );

        Map<String, Object> payload = Map.of(
                "printerId", defaultPrinterId,
                "title", title,
                "contentType", "pdf_base64",
                "content", base64Pdf,
                "options", options,
                "source", "ecommerce-project"
        );

        String responseBody = restClient.post()
                .uri("/printjobs")
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(String.class);

        return extractJobId(responseBody);
    }

    public String getJobState(String jobId) {
        if (jobId == null || jobId.isBlank()) {
            return null;
        }

        String responseBody = restClient.get()
                .uri("/printjobs/{id}/states", jobId)
                .retrieve()
                .body(String.class);

        return extractLatestState(responseBody);
    }

    private String extractJobId(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }

        String trimmed = responseBody.trim();
        String idValue = extractJsonStringOrNumberField(trimmed, "id");
        return idValue != null ? idValue : trimmed;
    }

    private String extractLatestState(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }

        return extractJsonStringOrNumberField(responseBody.trim(), "state");
    }

    private String extractJsonStringOrNumberField(String json, String fieldName) {
        String key = "\"" + fieldName + "\"";
        int keyIndex = json.indexOf(key);
        if (keyIndex < 0) {
            return null;
        }

        int colonIndex = json.indexOf(':', keyIndex + key.length());
        if (colonIndex < 0) {
            return null;
        }

        int i = colonIndex + 1;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        if (i >= json.length()) {
            return null;
        }

        if (json.charAt(i) == '"') {
            int start = i + 1;
            int end = json.indexOf('"', start);
            return end > start ? json.substring(start, end) : null;
        }

        int start = i;
        while (i < json.length() && (Character.isDigit(json.charAt(i)) || json.charAt(i) == '-')) {
            i++;
        }
        return i > start ? json.substring(start, i) : null;
    }
}