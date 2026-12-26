package com.restaurantsaas.restaurant_saas.payment;

import com.restaurantsaas.restaurant_saas.auth.CurrentUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;

@Service
public class PaymentService {

    record OrderToPay(String status, BigDecimal total) {}
    record PaymentRow(Long id, Long tenantId, Long orderId, String providerOrderId,
                      String status, BigDecimal amount, String currency, String settledVia) {}   // NEW field
    record RefundRow(Long id, Long orderId, String providerPaymentId, String status,
                     BigDecimal amount, String settledVia) {}                                    // NEW field

    private final JdbcClient jdbc;
    private final PaymentGateway gateway;
    private final int holdExtensionMinutes;

    public PaymentService(JdbcClient jdbc, PaymentGateway gateway,
                          @Value("${app.payment.hold-extension-minutes:10}") int holdExtensionMinutes) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.holdExtensionMinutes = holdExtensionMinutes;
        org.slf4j.LoggerFactory.getLogger(PaymentService.class)
                .info("Payment gateway in use: {}", gateway.name());
    }

    static long toMinor(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    /* ---------- 1. the customer presses Pay ---------- */

    @Transactional
    public StartedPayment start(CurrentUser user, Long orderId) {
        OrderToPay order = jdbc.sql("""
                SELECT status, total FROM orders
                WHERE id = :orderId AND tenant_id = :tenantId AND user_id = :userId
                """)
                .param("orderId", orderId)
                .param("tenantId", user.tenantId())
                .param("userId", user.id())
                .query(OrderToPay.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!"PENDING".equals(order.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a pending order can be paid");
        }

        boolean firstAttempt = jdbc.sql("""
                SELECT count(*) FROM payments WHERE order_id = :orderId AND tenant_id = :tenantId
                """)
                .param("orderId", orderId)
                .param("tenantId", user.tenantId())
                .query(Integer.class).single() == 0;

        long amountMinor = toMinor(order.total());
        GatewayOrder gatewayOrder = gateway.createOrder("order-" + orderId, amountMinor, "INR");

        Long paymentId = jdbc.sql("""
                INSERT INTO payments (tenant_id, order_id, method, provider_order_id, amount, currency, status)
                VALUES (:tenantId, :orderId, :method, :providerOrderId, :amount, 'INR', 'CREATED')
                RETURNING id
                """)
                .param("tenantId", user.tenantId())
                .param("orderId", orderId)
                .param("method", gateway.name())
                .param("providerOrderId", gatewayOrder.providerOrderId())
                .param("amount", order.total())
                .query(Long.class).single();

        if (firstAttempt) {
            jdbc.sql("""
                    UPDATE reservations
                    SET expires_at = GREATEST(expires_at, (now() + :minutes * interval '1 minute')::timestamp)
                    WHERE tenant_id = :tenantId AND order_id = :orderId AND status = 'RESERVED'
                    """)
                    .param("minutes", holdExtensionMinutes)
                    .param("tenantId", user.tenantId())
                    .param("orderId", orderId)
                    .update();
        }
        return new StartedPayment(paymentId, gateway.name(), gatewayOrder.providerOrderId(),
                gatewayOrder.publicKey(), amountMinor, "INR");
    }

    /* ---------- 2. path A: the browser reports the result ---------- */

    @Transactional
    public PaymentView confirm(CurrentUser user, Long paymentId, ConfirmRequest req) {
        PaymentRow payment = jdbc.sql("""
                SELECT p.id, p.tenant_id, p.order_id, p.provider_order_id, p.status, p.amount, p.currency,
                       p.settled_via
                FROM payments p
                JOIN orders o ON o.id = p.order_id AND o.tenant_id = p.tenant_id
                WHERE p.id = :paymentId AND p.tenant_id = :tenantId AND o.user_id = :userId
                """)
                .param("paymentId", paymentId)
                .param("tenantId", user.tenantId())
                .param("userId", user.id())
                .query(PaymentRow.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));

        if (!gateway.verifyBrowserConfirmation(payment.providerOrderId(), req.providerPaymentId(), req.signature())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment signature");
        }
        GatewayPayment gatewayPayment = gateway.fetchPayment(req.providerPaymentId());
        return settle(payment.providerOrderId(), gatewayPayment, SettleSource.BROWSER);       // NEW argument
    }

    /* ---------- 3. the single place where a payment changes an order ---------- */

    @Transactional
    public PaymentView settle(String providerOrderId, GatewayPayment gp, SettleSource source) {   // NEW parameter
        PaymentRow payment = jdbc.sql("""
                SELECT id, tenant_id, order_id, provider_order_id, status, amount, currency, settled_via
                FROM payments WHERE method = :method AND provider_order_id = :providerOrderId
                FOR UPDATE
                """)
                .param("method", gateway.name())
                .param("providerOrderId", providerOrderId)
                .query(PaymentRow.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown payment"));

        if (!providerOrderId.equals(gp.providerOrderId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment belongs to a different order");
        }
        // Already settled by an earlier path: change nothing, keep that path's name
        if (!"CREATED".equals(payment.status()) && !"FAILED".equals(payment.status())) {
            return view(payment, payment.status());
        }
        if ("failed".equals(gp.status())) {
            return setStatus(payment, "FAILED", gp.providerPaymentId(), source);
        }
        if (!"captured".equals(gp.status())) {
            return view(payment, payment.status());
        }
        if (gp.amountMinor() != toMinor(payment.amount()) || !payment.currency().equals(gp.currency())) {
            return setStatus(payment, "AMOUNT_MISMATCH", gp.providerPaymentId(), source);
        }

        int paid = jdbc.sql("""
                UPDATE orders SET status = 'PAID'
                WHERE id = :orderId AND tenant_id = :tenantId AND status = 'PENDING'
                """)
                .param("orderId", payment.orderId())
                .param("tenantId", payment.tenantId())
                .update();
        if (paid == 1) {
            jdbc.sql("""
                    UPDATE reservations SET status = 'CONFIRMED'
                    WHERE tenant_id = :tenantId AND order_id = :orderId AND status = 'RESERVED'
                    """)
                    .param("tenantId", payment.tenantId())
                    .param("orderId", payment.orderId())
                    .update();
            return setStatus(payment, "CAPTURED", gp.providerPaymentId(), source);
        }
        return setStatus(payment, "NEEDS_REFUND", gp.providerPaymentId(), source);
    }

    public boolean knows(String providerOrderId) {
        return jdbc.sql("SELECT count(*) FROM payments WHERE method = :method AND provider_order_id = :po")
                .param("method", gateway.name())
                .param("po", providerOrderId)
                .query(Integer.class).single() > 0;
    }

    /* ---------- 4. refund (admin) ---------- */

    @Transactional
    public PaymentView refund(CurrentUser admin, Long paymentId) {
        RefundRow p = jdbc.sql("""
                SELECT id, order_id, provider_payment_id, status, amount, settled_via FROM payments
                WHERE id = :id AND tenant_id = :tenantId FOR UPDATE
                """)
                .param("id", paymentId)
                .param("tenantId", admin.tenantId())
                .query(RefundRow.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));
        if (!"NEEDS_REFUND".equals(p.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only payments flagged for refund can be refunded");
        }
        gateway.refund(p.providerPaymentId(), toMinor(p.amount()));
        jdbc.sql("UPDATE payments SET status = 'REFUNDED', updated_at = now() WHERE id = :id")
                .param("id", paymentId).update();
        return new PaymentView(p.id(), p.orderId(), "REFUNDED", p.amount(), "INR", p.settledVia());
    }

    /* ---------- 5. list the attempts of an order ---------- */

    public List<PaymentView> list(CurrentUser user, Long orderId) {
        return jdbc.sql("""
                SELECT p.id AS payment_id, p.order_id, p.status, p.amount, p.currency, p.settled_via
                FROM payments p
                JOIN orders o ON o.id = p.order_id AND o.tenant_id = p.tenant_id
                WHERE p.order_id = :orderId AND p.tenant_id = :tenantId
                  AND (:admin OR o.user_id = :userId)
                ORDER BY p.id
                """)
                .param("orderId", orderId)
                .param("tenantId", user.tenantId())
                .param("admin", user.isAdmin())
                .param("userId", user.id())
                .query(PaymentView.class).list();
    }

    private PaymentView setStatus(PaymentRow payment, String status, String providerPaymentId, SettleSource source) {
        jdbc.sql("""
                UPDATE payments
                SET status = :status, provider_payment_id = :providerPaymentId,
                    settled_via = :via, updated_at = now()
                WHERE id = :id
                """)
                .param("status", status)
                .param("providerPaymentId", providerPaymentId)
                .param("via", source.name())                                                     // NEW
                .param("id", payment.id())
                .update();
        return new PaymentView(payment.id(), payment.orderId(), status, payment.amount(),
                payment.currency(), source.name());
    }

    private PaymentView view(PaymentRow p, String status) {
        return new PaymentView(p.id(), p.orderId(), status, p.amount(), p.currency(), p.settledVia());
    }
}