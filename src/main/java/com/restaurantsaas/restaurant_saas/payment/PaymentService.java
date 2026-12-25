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
                      String status, BigDecimal amount, String currency) {}

    private final JdbcClient jdbc;
    private final PaymentGateway gateway;
    private final int holdExtensionMinutes;

    public PaymentService(JdbcClient jdbc, PaymentGateway gateway,
                          @Value("${app.payment.hold-extension-minutes:10}") int holdExtensionMinutes) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.holdExtensionMinutes = holdExtensionMinutes;
    }

    // Gateways count in the smallest unit: 440.00 rupees is 44000 paise
    static long toMinor(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    /* ---------- 1. the customer presses Pay ---------- */

    @Transactional
    public StartedPayment start(CurrentUser user, Long orderId) {
        // Only the owner may pay, and the amount always comes from OUR order, never from the client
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

        // A customer who is in the middle of paying must not lose the stock hold: extend it, once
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

    /* ---------- 2. the browser reports the result ---------- */

    @Transactional
    public PaymentView confirm(CurrentUser user, Long paymentId, ConfirmRequest req) {
        PaymentRow payment = jdbc.sql("""
                SELECT p.id, p.tenant_id, p.order_id, p.provider_order_id, p.status, p.amount, p.currency
                FROM payments p
                JOIN orders o ON o.id = p.order_id AND o.tenant_id = p.tenant_id
                WHERE p.id = :paymentId AND p.tenant_id = :tenantId AND o.user_id = :userId
                """)
                .param("paymentId", paymentId)
                .param("tenantId", user.tenantId())
                .param("userId", user.id())
                .query(PaymentRow.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));

        // Step A: is the message genuine? (signature)
        if (!gateway.verifyBrowserConfirmation(payment.providerOrderId(), req.providerPaymentId(), req.signature())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment signature");
        }
        // Step B: ask the gateway what really happened
        GatewayPayment gatewayPayment = gateway.fetchPayment(req.providerPaymentId());
        return settle(payment.providerOrderId(), gatewayPayment);
    }

    /* ---------- 3. the single place where a payment changes an order ---------- */

    // Safe to call any number of times, from the browser path or (session P2) the webhook
    @Transactional
    public PaymentView settle(String providerOrderId, GatewayPayment gp) {
        // Lock this payment row so two simultaneous confirmations take turns
        PaymentRow payment = jdbc.sql("""
                SELECT id, tenant_id, order_id, provider_order_id, status, amount, currency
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
        // Already settled once: do nothing (idempotent)
        if (!"CREATED".equals(payment.status()) && !"FAILED".equals(payment.status())) {
            return view(payment, payment.status());
        }
        if ("failed".equals(gp.status())) {
            return setStatus(payment, "FAILED", gp.providerPaymentId());
        }
        if (!"captured".equals(gp.status())) {
            return view(payment, payment.status());          // authorized only: not money yet
        }
        // Captured, but is it the right amount? Never mark an order paid for the wrong sum
        if (gp.amountMinor() != toMinor(payment.amount()) || !payment.currency().equals(gp.currency())) {
            return setStatus(payment, "AMOUNT_MISMATCH", gp.providerPaymentId());
        }

        // Guarded update: only a PENDING order can become PAID, exactly once
        int paid = jdbc.sql("""
                UPDATE orders SET status = 'PAID'
                WHERE id = :orderId AND tenant_id = :tenantId AND status IN ('PENDING')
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
            return setStatus(payment, "CAPTURED", gp.providerPaymentId());
        }
        // Money arrived but the order was already cancelled (or already paid by another attempt)
        return setStatus(payment, "NEEDS_REFUND", gp.providerPaymentId());
    }

    /* ---------- 4. list the attempts of an order ---------- */

    public List<PaymentView> list(CurrentUser user, Long orderId) {
        List<PaymentView> payments =  jdbc.sql("""
                SELECT p.id AS payment_id, p.order_id, p.status, p.amount, p.currency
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
            if(payments.isEmpty())
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found");
            return payments;
    }

    private PaymentView setStatus(PaymentRow payment, String status, String providerPaymentId) {
        jdbc.sql("""
                UPDATE payments SET status = :status, provider_payment_id = :providerPaymentId, updated_at = now()
                WHERE id = :id
                """)
                .param("status", status)
                .param("providerPaymentId", providerPaymentId)
                .param("id", payment.id())
                .update();
        return view(payment, status);
    }

    private PaymentView view(PaymentRow p, String status) {
        return new PaymentView(p.id(), p.orderId(), status, p.amount(), p.currency());
    }
}