package com.restaurantsaas.restaurant_saas.payment;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Behaves like a real gateway, entirely in memory. Used for learning, demos and automated tests.
@Component
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "fake", matchIfMissing = true)
public class FakeGateway implements PaymentGateway {

    private static final String SECRET = "fake-gateway-secret";
    private static final String WEBHOOK_SECRET = "fake-webhook-secret";

    private final Map<String, Long> orderAmounts = new ConcurrentHashMap<>();
    private final Map<String, GatewayPayment> payments = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "FAKE";
    }

    @Override
    public GatewayOrder createOrder(String receipt, long amountMinor, String currency) {
        String id = "fake_order_" + UUID.randomUUID().toString().substring(0, 8);
        orderAmounts.put(id, amountMinor);
        return new GatewayOrder(id, "fake_public_key");
    }

    @Override
    public boolean verifyBrowserConfirmation(String providerOrderId, String providerPaymentId, String signature) {
        return Hmac.matches(sign(providerOrderId, providerPaymentId), signature);
    }

    @Override
    public GatewayPayment fetchPayment(String providerPaymentId) {
        GatewayPayment payment = payments.get(providerPaymentId);
        if (payment == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown payment");
        }
        return payment;
    }


    @Override
    public boolean verifyWebhookSignature(String rawBody, String signature) {
        return Hmac.matches(signWebhook(rawBody), signature);
    }

    public static String signWebhook(String rawBody) {
        return Hmac.sha256Hex(WEBHOOK_SECRET, rawBody);
    }

    @Override
    public String refund(String providerPaymentId, long amountMinor) {
        if (!payments.containsKey(providerPaymentId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown payment");
        }
        return "fake_refund_" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Override
    public List<GatewayPayment> fetchPaymentsForOrder(String providerOrderId) {
        return payments.values().stream()
                .filter(p -> p.providerOrderId().equals(providerOrderId))
                .toList();
    }
    // ---- what the customer's card payment would do, for demos and tests ----

    public String simulateCapture(String providerOrderId) {
        return simulate(providerOrderId, "captured", orderAmounts.get(providerOrderId));
    }

    public String simulateCapture(String providerOrderId, long amountMinor) {
        return simulate(providerOrderId, "captured", amountMinor);
    }

    public String simulateFailure(String providerOrderId) {
        return simulate(providerOrderId, "failed", orderAmounts.get(providerOrderId));
    }

    private String simulate(String providerOrderId, String status, Long amountMinor) {
        if (amountMinor == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown gateway order");
        }
        String paymentId = "fake_pay_" + UUID.randomUUID().toString().substring(0, 8);
        payments.put(paymentId, new GatewayPayment(paymentId, providerOrderId, status, amountMinor, "INR"));
        return paymentId;
    }

    public static String sign(String providerOrderId, String providerPaymentId) {
        return Hmac.sha256Hex(SECRET, providerOrderId + "|" + providerPaymentId);
    }
}