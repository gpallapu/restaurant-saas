package com.restaurantsaas.restaurant_saas.payment;

import org.springframework.boot.json.JsonParserFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.Set;

@Service
public class WebhookService {

    private static final Set<String> SETTLING = Set.of("payment.captured", "order.paid", "payment.failed");

    private final JdbcClient jdbc;
    private final PaymentGateway gateway;
    private final PaymentService payments;

    public WebhookService(JdbcClient jdbc, PaymentGateway gateway, PaymentService payments) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.payments = payments;
    }

    // One transaction: if settling fails, the event record is rolled back too,
    // so the gateway's retry is processed instead of being skipped as "already seen"
    @Transactional
    public void handle(String rawBody, String signature, String eventId) {
        // 1. Is it really from the gateway? Check BEFORE reading anything in it
        if (!gateway.verifyWebhookSignature(rawBody, signature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }
        if (eventId == null || eventId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing event id");
        }
        Map<String, Object> root;
        try {
            root = JsonParserFactory.getJsonParser().parseMap(rawBody);
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unreadable body");
        }
        String type = String.valueOf(root.get("event"));

        // 2. Seen this event before? The database refuses a second copy
        int inserted = jdbc.sql("""
                INSERT INTO payment_events (provider, event_id, event_type) VALUES (:p, :e, :t)
                ON CONFLICT (provider, event_id) DO NOTHING
                """)
                .param("p", gateway.name()).param("e", eventId).param("t", type).update();
        if (inserted == 0 || !SETTLING.contains(type)) {
            return;
        }

        // 3. Read the payment out of the event and settle it
        Map<String, Object> entity = child(child(child(root, "payload"), "payment"), "entity");
        if (entity == null) {
            return;
        }
        GatewayPayment gp = new GatewayPayment((String) entity.get("id"), (String) entity.get("order_id"),
                (String) entity.get("status"), ((Number) entity.get("amount")).longValue(),
                (String) entity.get("currency"));
        if (gp.providerOrderId() == null || !payments.knows(gp.providerOrderId())) {
            return;                                   // not ours: acknowledge and ignore
        }
        payments.settle(gp.providerOrderId(), gp , SettleSource.WEBHOOK);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> child(Map<String, Object> map, String key) {
        Object value = map == null ? null : map.get(key);
        return value instanceof Map ? (Map<String, Object>) value : null;
    }
}