package com.restaurantsaas.restaurant_saas.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Component
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "razorpay")
public class RazorpayGateway implements PaymentGateway {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() {};

    private final RestClient http;
    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;

    public RazorpayGateway(@Value("${razorpay.key-id}") String keyId,
                           @Value("${razorpay.key-secret}") String keySecret,
                           @Value("${razorpay.webhook-secret}") String webhookSecret) {
        if (keyId.isBlank() || keySecret.isBlank()) {
            throw new IllegalStateException(
                    "Set the environment variables RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET before using razorpay");
        }
        this.keyId = keyId;
        this.keySecret = keySecret;
        this.webhookSecret = webhookSecret;
        this.http = RestClient.builder()
                .baseUrl("https://api.razorpay.com/v1")
                .defaultHeaders(h -> h.setBasicAuth(keyId, keySecret))   // Basic auth: key id and secret
                .build();
    }

    @Override
    public String name() {
        return "RAZORPAY";
    }

    @Override
    public GatewayOrder createOrder(String receipt, long amountMinor, String currency) {
        Map<String, Object> res = call(() -> http.post().uri("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", amountMinor, "currency", currency, "receipt", receipt))
                .retrieve().body(MAP));
        return new GatewayOrder((String) res.get("id"), keyId);          // the key id is public by design
    }

    @Override
    public boolean verifyBrowserConfirmation(String providerOrderId, String providerPaymentId, String signature) {
        return Hmac.matches(Hmac.sha256Hex(keySecret, providerOrderId + "|" + providerPaymentId), signature);
    }

    @Override
    public GatewayPayment fetchPayment(String providerPaymentId) {
        Map<String, Object> res = call(() -> http.get().uri("/payments/{id}", providerPaymentId)
                .retrieve().body(MAP));
        return toPayment(res);
    }

    @Override
    public boolean verifyWebhookSignature(String rawBody, String signature) {
        return !webhookSecret.isBlank() && Hmac.matches(Hmac.sha256Hex(webhookSecret, rawBody), signature);
    }

    @Override
    public String refund(String providerPaymentId, long amountMinor) {
        Map<String, Object> res = call(() -> http.post().uri("/payments/{id}/refund", providerPaymentId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", amountMinor))
                .retrieve().body(MAP));
        return (String) res.get("id");
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<GatewayPayment> fetchPaymentsForOrder(String providerOrderId) {
        Map<String, Object> res = call(() -> http.get().uri("/orders/{id}/payments", providerOrderId)
                .retrieve().body(MAP));
        List<Map<String, Object>> items = (List<Map<String, Object>>) res.get("items");
        return items.stream().map(RazorpayGateway::toPayment).toList();
    }

    private static GatewayPayment toPayment(Map<String, Object> m) {
        return new GatewayPayment((String) m.get("id"), (String) m.get("order_id"), (String) m.get("status"),
                ((Number) m.get("amount")).longValue(), (String) m.get("currency"));
    }

    // Any network or gateway error becomes a clean 502 for our caller
    private <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment gateway error");
        }
    }
}