package com.restaurantsaas.restaurant_saas.payment;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/dev")
@ConditionalOnProperty(name = "app.payment.provider", havingValue = "fake", matchIfMissing = true)
public class FakeCheckoutController {

    private final FakeGateway gateway;

    public FakeCheckoutController(FakeGateway gateway) {
        this.gateway = gateway;
    }

    // Pretends the customer paid successfully; returns what the real checkout window would return
    @PostMapping("/fake-checkout/{providerOrderId}")
    public Map<String, String> pay(@PathVariable String providerOrderId) {
        String paymentId = gateway.simulateCapture(providerOrderId);
        return Map.of("providerPaymentId", paymentId,
                "signature", FakeGateway.sign(providerOrderId, paymentId));
    }
}