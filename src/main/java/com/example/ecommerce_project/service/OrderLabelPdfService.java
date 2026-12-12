package com.example.ecommerce_project.service;

import com.example.ecommerce_project.model.Order;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

@Service
public class OrderLabelPdfService {

    private static final float POINTS_PER_INCH = 72f;

    // 2.28" x 1.57" (~58mm x 40mm) in Landscape
    private static final float LABEL_WIDTH = 2.28f * POINTS_PER_INCH;
    private static final float LABEL_HEIGHT = 1.57f * POINTS_PER_INCH;

    public byte[] generate(Order order) {
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

            Rectangle pageSize = new Rectangle(LABEL_WIDTH, LABEL_HEIGHT);
            Document document = new Document(pageSize, 6f, 6f, 5f, 5f);

            PdfWriter.getInstance(document, outputStream);
            document.open();

            BaseFont baseFont = loadBaseFont();

            Font orderFont = new Font(baseFont, 8.2f, Font.BOLD);
            Font nameFont = new Font(baseFont, 7.6f, Font.BOLD);
            Font phoneFont = new Font(baseFont, 7.4f, Font.BOLD);
            Font addressFont = new Font(baseFont, 6.8f, Font.NORMAL);

            // 1. Order number
            addCenteredBlock(document, "ORDER #" + safeId(order), orderFont, 2.5f);

            // 2. Customer name & phone
            addCenteredBlock(document, nonEmpty(order.getCustomerName(), "Customer"), nameFont, 1.5f);
            addCenteredBlock(document, nonEmpty(order.getPhoneNumber(), "-"), phoneFont, 4.5f);

            // 3. City & full address
            String city = safe(order.getCity());
            if (!city.isBlank()) {
                addCenteredBlock(document, city, addressFont, 1.5f);
            }

            addCenteredBlock(document, nonEmpty(order.getAddress(), "-"), addressFont, 0f);

            document.close();
            return outputStream.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not generate order label PDF for order " + order.getId(), exception);
        }
    }

    private BaseFont loadBaseFont() throws Exception {
        ClassPathResource fontResource = new ClassPathResource("fonts/NotoSansGeorgian-Regular.ttf");

        if (fontResource.exists()) {
            try (InputStream inputStream = fontResource.getInputStream()) {
                byte[] fontBytes = inputStream.readAllBytes();
                return BaseFont.createFont(
                        "NotoSansGeorgian-Regular.ttf",
                        BaseFont.IDENTITY_H,
                        BaseFont.EMBEDDED,
                        true,
                        fontBytes,
                        null
                );
            }
        }

        return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
    }

    private void addCenteredBlock(Document document, String text, Font font, float spacingAfter) throws Exception {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        table.setSpacingAfter(spacingAfter);

        PdfPCell cell = new PdfPCell(new Phrase(safe(text), font));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(0f);
        cell.setLeading(0f, 1.15f);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setNoWrap(false);

        table.addCell(cell);
        document.add(table);
    }

    private String safeId(Order order) {
        return order != null && order.getId() != null ? String.valueOf(order.getId()) : "-";
    }

    private String nonEmpty(String value, String fallback) {
        String safeValue = safe(value);
        return safeValue.isBlank() ? fallback : safeValue;
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }
}