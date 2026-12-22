package com.example.ecommerce_project.service;

import com.example.ecommerce_project.model.Order;
import com.example.ecommerce_project.model.OrderItem;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.hibernate.Hibernate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.util.Collections;
import java.util.List;

@Service
public class OrderLabelPdfService {

    private static final Logger log = LoggerFactory.getLogger(OrderLabelPdfService.class);
    private static final float POINTS_PER_INCH = 72f;
    private static final DecimalFormat PRICE_FORMAT = new DecimalFormat("#,##0.##");
    private static final String DEFAULT_SIGN_OFF = "\u10de\u10d0\u10e2\u10d8\u10d5\u10e1\u10ea\u10d4\u10db\u10d8\u10d7 3DStudio";

    private final float labelWidth;
    private final float labelHeight;
    private final float topOffsetPt;
    private final String signOffText;
    private final String currencyLabel;
    private final String footerBannerPath;

    public OrderLabelPdfService(
            @Value("${label.pdf.width-mm:100}") float widthMm,
            @Value("${label.pdf.height-mm:150}") float heightMm,
            @Value("${label.pdf.top-offset-pt:0}") float topOffsetPt,
            @Value("${label.sign-off:" + DEFAULT_SIGN_OFF + "}") String signOffText,
            @Value("${label.currency:\u10da}") String currencyLabel,
            @Value("${label.footer-banner-path:labels/footer-banner.png}") String footerBannerPath
    ) {
        this.labelWidth = (widthMm / 25.4f) * POINTS_PER_INCH;
        this.labelHeight = (heightMm / 25.4f) * POINTS_PER_INCH;
        this.topOffsetPt = Math.max(0f, topOffsetPt);
        this.signOffText = sanitizeSignOff(signOffText);
        this.currencyLabel = sanitizeCurrency(currencyLabel);
        this.footerBannerPath = footerBannerPath;
    }

    public byte[] generate(Order order) {
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

            float margin = 8f;
            Rectangle pageSize = new Rectangle(labelWidth, labelHeight);
            Document document = new Document(pageSize, margin, margin, margin, margin);

            PdfWriter.getInstance(document, outputStream);
            document.open();

            BaseFont baseFont = loadBaseFont();

            Font titleFont = new Font(baseFont, 12.5f, Font.BOLD);
            Font sectionFont = new Font(baseFont, 8.8f, Font.BOLD);
            Font bodyFont = new Font(baseFont, 7.8f, Font.NORMAL);
            Font bodyBoldFont = new Font(baseFont, 7.8f, Font.BOLD);
            Font smallBoldFont = new Font(baseFont, 7.0f, Font.BOLD);
            Font smallFont = new Font(baseFont, 6.6f, Font.NORMAL);
            Font signOffFont = new Font(baseFont, 8.0f, Font.BOLD);

            Color borderGray = new Color(175, 175, 175);

            // Outer wrapper centered both horizontally and vertically inside 100x150mm
            float usableHeight = Math.max(0f, (document.top() - document.bottom()) - topOffsetPt);

            PdfPTable outer = new PdfPTable(1);
            outer.setWidthPercentage(98);
            outer.setHorizontalAlignment(Element.ALIGN_CENTER);

            PdfPCell outerCell = new PdfPCell();
            outerCell.setBorder(Rectangle.NO_BORDER);
            outerCell.setMinimumHeight(usableHeight);
            outerCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            outerCell.setPaddingTop(topOffsetPt);
            outerCell.setPaddingBottom(2f);
            outerCell.setPaddingLeft(1f);
            outerCell.setPaddingRight(1f);

            // 1. Header
            PdfPTable header = new PdfPTable(new float[]{0.65f, 0.35f});
            header.setWidthPercentage(100);
            header.setSpacingAfter(5f);
            header.addCell(cell("ORDER #" + safeId(order), titleFont, Element.ALIGN_LEFT, 0f, null));
            header.addCell(cell("3dstudio.ge", sectionFont, Element.ALIGN_RIGHT, 0f, null));
            outerCell.addElement(header);

            // 2. Customer & Address
            PdfPTable customerBox = new PdfPTable(1);
            customerBox.setWidthPercentage(100);
            customerBox.setSpacingAfter(6f);

            PdfPCell customerCell = new PdfPCell();
            customerCell.setPadding(5f);
            customerCell.setBorderColor(borderGray);
            customerCell.setBorderWidth(0.7f);

            customerCell.addElement(new Phrase(nonEmpty(order.getCustomerName(), "Customer"), bodyBoldFont));
            customerCell.addElement(new Phrase("ტელ: " + nonEmpty(order.getPhoneNumber(), "-"), bodyFont));

            String address = joinNonBlank(", ", safe(order.getCity()), safe(order.getAddress()));
            if (!address.isBlank()) {
                customerCell.addElement(new Phrase("მისამართი: " + truncate(address, 95), bodyFont));
            }
            if (!safe(order.getNotes()).isBlank()) {
                customerCell.addElement(new Phrase("შენიშვნა: " + truncate(safe(order.getNotes()), 85), smallFont));
            }
            customerBox.addCell(customerCell);
            outerCell.addElement(customerBox);

            // 3. Items
            List<OrderItem> items = safeItems(order);
            if (!items.isEmpty()) {
                outerCell.addElement(singleLine("შეკვეთილი ნივთები", sectionFont, Element.ALIGN_LEFT, 2.5f));

                PdfPTable itemsTable = new PdfPTable(new float[]{0.48f, 0.17f, 0.17f, 0.18f});
                itemsTable.setWidthPercentage(100);
                itemsTable.setSpacingAfter(6f);

                itemsTable.addCell(headerCell("პროდუქტი / ფერი", smallBoldFont, Element.ALIGN_LEFT, borderGray));
                itemsTable.addCell(headerCell("რაოდ.", smallBoldFont, Element.ALIGN_CENTER, borderGray));
                itemsTable.addCell(headerCell("ფასი", smallBoldFont, Element.ALIGN_RIGHT, borderGray));
                itemsTable.addCell(headerCell("ჯამი", smallBoldFont, Element.ALIGN_RIGHT, borderGray));

                for (OrderItem item : items) {
                    String name = nonEmpty(item.getProductName(), "Item");
                    String color = safe(item.getSelectedColorName());
                    String label = color.isBlank() ? name : name + " (" + color + ")";
                    int qty = item.getQuantity() != null ? item.getQuantity() : 1;
                    BigDecimal unitPrice = item.getPrice() != null ? item.getPrice() : BigDecimal.ZERO;
                    BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(qty));

                    itemsTable.addCell(rowCell(truncate(label, 42), bodyFont, Element.ALIGN_LEFT, borderGray));
                    itemsTable.addCell(rowCell(String.valueOf(qty), bodyBoldFont, Element.ALIGN_CENTER, borderGray));
                    itemsTable.addCell(rowCell(formatMoney(unitPrice), smallFont, Element.ALIGN_RIGHT, borderGray));
                    itemsTable.addCell(rowCell(formatMoney(lineTotal), bodyBoldFont, Element.ALIGN_RIGHT, borderGray));
                }
                outerCell.addElement(itemsTable);
            }

            // 4. Total
            BigDecimal total = order.getTotalAmount() != null ? order.getTotalAmount() : calculateItemsTotal(items);
            PdfPTable totalTable = new PdfPTable(new float[]{0.5f, 0.5f});
            totalTable.setWidthPercentage(100);
            totalTable.setSpacingAfter(5f);
            totalTable.addCell(cell("სულ გადასახდელი:", sectionFont, Element.ALIGN_LEFT, 1f, null));
            totalTable.addCell(cell(formatMoney(total), titleFont, Element.ALIGN_RIGHT, 1f, null));
            outerCell.addElement(totalTable);

            // 5. Sign-off
            outerCell.addElement(singleLine(safe(signOffText), signOffFont, Element.ALIGN_CENTER, 6f));

            // 6. Single Footer Banner Image
            Image banner = loadImage(footerBannerPath);
            if (banner != null) {
                float usableWidth = (labelWidth - (margin * 2f)) * 0.96f;
                float maxBannerHeight = 100f;
                banner.scaleToFit(usableWidth, maxBannerHeight);

                PdfPTable bannerTable = new PdfPTable(1);
                bannerTable.setWidthPercentage(100);

                PdfPCell bannerCell = new PdfPCell(banner, false);
                bannerCell.setBorder(Rectangle.NO_BORDER);
                bannerCell.setHorizontalAlignment(Element.ALIGN_CENTER);
                bannerCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                bannerCell.setPadding(0f);

                bannerTable.addCell(bannerCell);
                outerCell.addElement(bannerTable);
            }

            outer.addCell(outerCell);
            document.add(outer);

            document.close();
            return outputStream.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not generate order label PDF for order " + order.getId(), exception);
        }
    }

    private String sanitizeCurrency(String currency) {
        String value = safe(currency);
        if (value.isBlank() || "\u20be".equals(value) || value.contains("\ufffd") || value.contains("\u00e2")) {
            return "\u10da"; // ლ
        }
        return value;
    }

    private String sanitizeSignOff(String signOff) {
        String value = safe(signOff);
        if (value.isBlank() || value.contains("\ufffd") || value.contains("\u00e1") || value.contains("\u00a2")) {
            return DEFAULT_SIGN_OFF;
        }
        return value;
    }

    private List<OrderItem> safeItems(Order order) {
        if (order == null || order.getOrderItems() == null) {
            return Collections.emptyList();
        }
        if (!Hibernate.isInitialized(order.getOrderItems())) {
            log.warn("Order {} orderItems collection was not initialized before PDF generation", order.getId());
            return Collections.emptyList();
        }
        return order.getOrderItems();
    }

    private BigDecimal calculateItemsTotal(List<OrderItem> items) {
        if (items == null || items.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return items.stream()
                .map(i -> {
                    int qty = i.getQuantity() != null ? i.getQuantity() : 1;
                    BigDecimal price = i.getPrice() != null ? i.getPrice() : BigDecimal.ZERO;
                    return price.multiply(BigDecimal.valueOf(qty));
                })
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String formatMoney(BigDecimal amount) {
        BigDecimal value = amount != null ? amount : BigDecimal.ZERO;
        return PRICE_FORMAT.format(value) + " " + currencyLabel;
    }

    private Image loadImage(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        try {
            ClassPathResource resource = new ClassPathResource(path);
            if (!resource.exists()) {
                log.warn("Label image resource not found: {}", path);
                return null;
            }
            try (InputStream in = resource.getInputStream()) {
                return Image.getInstance(in.readAllBytes());
            }
        } catch (Exception ex) {
            log.warn("Could not load label image resource {}: {}", path, ex.getMessage());
            return null;
        }
    }

    private PdfPTable singleLine(String text, Font font, int align, float spacingAfter) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100);
        table.setSpacingAfter(spacingAfter);
        table.addCell(cell(text, font, align, 0f, null));
        return table;
    }

    private PdfPCell headerCell(String text, Font font, int align, Color borderColor) {
        PdfPCell c = cell(text, font, align, 3f, borderColor);
        c.setBackgroundColor(new Color(242, 242, 242));
        c.setNoWrap(true);
        return c;
    }

    private PdfPCell rowCell(String text, Font font, int align, Color borderColor) {
        return cell(text, font, align, 3f, borderColor);
    }

    private PdfPCell cell(String text, Font font, int align, float padding, Color borderColor) {
        PdfPCell c = new PdfPCell(new Phrase(safe(text), font));
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(padding);
        if (borderColor != null) {
            c.setBorder(Rectangle.BOX);
            c.setBorderColor(borderColor);
            c.setBorderWidth(0.6f);
        } else {
            c.setBorder(Rectangle.NO_BORDER);
        }
        return c;
    }

    private BaseFont loadBaseFont() throws Exception {
        ClassPathResource fontResource = new ClassPathResource("fonts/NotoSansGeorgian-Regular.ttf");
        if (fontResource.exists()) {
            try (InputStream inputStream = fontResource.getInputStream()) {
                return BaseFont.createFont(
                        "NotoSansGeorgian-Regular.ttf",
                        BaseFont.IDENTITY_H,
                        BaseFont.EMBEDDED,
                        true,
                        inputStream.readAllBytes(),
                        null
                );
            }
        }
        return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
    }

    private String joinNonBlank(String sep, String a, String b) {
        if (a.isBlank()) return b;
        if (b.isBlank()) return a;
        return a + sep + b;
    }

    private String truncate(String value, int maxLen) {
        if (value.length() <= maxLen) return value;
        return value.substring(0, Math.max(0, maxLen - 1)) + "…";
    }

    private String safeId(Order order) {
        return order != null && order.getId() != null ? String.valueOf(order.getId()) : "-";
    }

    private String nonEmpty(String value, String fallback) {
        String s = safe(value);
        return s.isBlank() ? fallback : s;
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }
}