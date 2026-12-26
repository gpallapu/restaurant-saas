package com.restaurantsaas.restaurant_saas.payment;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/dev")
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "fake", matchIfMissing = true)
public class FakeCheckoutController {

    private final FakeGateway gateway;
    private final WebhookService webhooks;

    public FakeCheckoutController(FakeGateway gateway , WebhookService webhooks) {
        this.gateway = gateway;
        this.webhooks = webhooks;
    }

    // Pretends the customer paid successfully; returns what the real checkout window would return
    @PostMapping("/fake-checkout/{providerOrderId}")
    public Map<String, String> pay(@PathVariable String providerOrderId) {
        String paymentId = gateway.simulateCapture(providerOrderId);
        return Map.of("providerPaymentId", paymentId,
                "signature", FakeGateway.sign(providerOrderId, paymentId));
    }

    // Pretends Razorpay called our webhook (path B): builds a signed event and delivers it
    @PostMapping("/fake-webhook/{providerOrderId}")
    public Map<String, String> webhook(@PathVariable String providerOrderId) {
        String paymentId = gateway.simulateCapture(providerOrderId);
        GatewayPayment p = gateway.fetchPayment(paymentId);
        String body = """
                {"entity":"event","event":"payment.captured","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%d,"currency":"%s","status":"captured"}}}}
                """.formatted(p.providerPaymentId(), p.providerOrderId(), p.amountMinor(), p.currency()).trim();
        String eventId = "evt_" + UUID.randomUUID().toString().substring(0, 8);
        webhooks.handle(body, FakeGateway.signWebhook(body), eventId);   // the real webhook code runs here
        return Map.of("eventId", eventId, "providerPaymentId", paymentId);
    }
}