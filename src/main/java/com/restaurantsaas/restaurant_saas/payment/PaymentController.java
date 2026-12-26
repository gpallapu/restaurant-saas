package com.restaurantsaas.restaurant_saas.payment;

import com.restaurantsaas.restaurant_saas.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @PostMapping("/orders/{orderId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public StartedPayment start(@AuthenticationPrincipal Jwt jwt, @PathVariable Long orderId) {
        return service.start(CurrentUser.from(jwt), orderId);
    }

    @PostMapping("/payments/{paymentId}/confirm")
    public PaymentView confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable Long paymentId,
                               @Valid @RequestBody ConfirmRequest req) {
        return service.confirm(CurrentUser.from(jwt), paymentId, req);
    }

    @GetMapping("/orders/{orderId}/payments")
    public List<PaymentView> list(@AuthenticationPrincipal Jwt jwt, @PathVariable Long orderId) {
        return service.list(CurrentUser.from(jwt), orderId);
    }

    @PostMapping("/payments/{paymentId}/refund")
    public PaymentView refund(@AuthenticationPrincipal Jwt jwt, @PathVariable Long paymentId) {
        return service.refund(CurrentUser.from(jwt), paymentId);
    }
}