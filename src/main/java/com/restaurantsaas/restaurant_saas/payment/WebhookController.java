package com.restaurantsaas.restaurant_saas.payment;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/webhooks")
public class WebhookController {

    private final WebhookService service;

    public WebhookController(WebhookService service) {
        this.service = service;
    }

    // The body is taken as plain text on purpose: the signature covers the exact bytes received,
    // so it must be checked before any JSON parsing could change anything
    @PostMapping("/razorpay")
    public ResponseEntity<Void> razorpay(@RequestBody String rawBody,
                                         @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
                                         @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        service.handle(rawBody, signature, eventId);
        return ResponseEntity.ok().build();
    }
}