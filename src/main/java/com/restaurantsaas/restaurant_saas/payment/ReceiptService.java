package com.restaurantsaas.restaurant_saas.payment;

import com.restaurantsaas.restaurant_saas.auth.CurrentUser;
import com.restaurantsaas.restaurant_saas.order.OrderLine;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

@Service
public class ReceiptService {

    record Header(Long id, String status, BigDecimal total, LocalDateTime createdAt, String restaurant) {}

    private static final Set<String> PAID_STATES = Set.of("PAID", "PREPARING", "READY", "COLLECTED");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");

    private final JdbcClient jdbc;

    public ReceiptService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public byte[] build(CurrentUser user, Long orderId) {
        Header h = jdbc.sql("""
                SELECT o.id, o.status, o.total, o.created_at, t.name AS restaurant
                FROM orders o JOIN tenants t ON t.id = o.tenant_id
                WHERE o.id = :orderId AND o.tenant_id = :tenantId AND (:admin OR o.user_id = :userId)
                """)
                .param("orderId", orderId)
                .param("tenantId", user.tenantId())
                .param("admin", user.isAdmin())
                .param("userId", user.id())
                .query(Header.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!PAID_STATES.contains(h.status())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No receipt for an unpaid order");
        }
        List<OrderLine> lines = jdbc.sql("""
                SELECT name, unit_price, quantity FROM order_items
                WHERE order_id = :orderId AND tenant_id = :tenantId ORDER BY name
                """)
                .param("orderId", orderId)
                .param("tenantId", user.tenantId())
                .query(OrderLine.class).list();
        String paymentRef = jdbc.sql("""
                SELECT provider_payment_id FROM payments
                WHERE order_id = :orderId AND tenant_id = :tenantId AND status = 'CAPTURED' LIMIT 1
                """)
                .param("orderId", orderId)
                .param("tenantId", user.tenantId())
                .query(String.class).optional().orElse("-");
        return render(h, lines, paymentRef);
    }

    private byte[] render(Header h, List<OrderLine> lines, String paymentRef) {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A5);
            doc.addPage(page);
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font plain = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = page.getMediaBox().getHeight() - 50;
                text(cs, bold, 16, 40, y, ascii(h.restaurant()));
                y -= 22;
                text(cs, plain, 10, 40, y, "Receipt for order #" + h.id());
                y -= 14;
                text(cs, plain, 10, 40, y, h.createdAt().format(DATE));
                y -= 14;
                text(cs, plain, 10, 40, y, "Payment reference: " + ascii(paymentRef));
                y -= 26;
                for (OrderLine l : lines) {
                    text(cs, plain, 11, 40, y, ascii(l.name()));
                    text(cs, plain, 11, 240, y, l.quantity() + " x " + l.unitPrice().toPlainString());
                    text(cs, plain, 11, 330, y,
                            l.unitPrice().multiply(BigDecimal.valueOf(l.quantity())).toPlainString());
                    y -= 16;
                }
                y -= 10;
                text(cs, bold, 12, 40, y, "Total (INR): " + h.total().toPlainString());
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not build the receipt", e);
        }
    }

    private static void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String s)
            throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(s);
        cs.endText();
    }

    // The built-in PDF fonts cover basic Latin only; other characters are shown as ?
    private static String ascii(String s) {
        StringBuilder b = new StringBuilder();
        s.chars().forEach(c -> b.append(c >= 32 && c <= 126 ? (char) c : '?'));
        return b.toString();
    }
}