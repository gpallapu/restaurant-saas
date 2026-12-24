package com.restaurantsaas.restaurant_saas.order;

import com.restaurantsaas.restaurant_saas.auth.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping("/carts/{cartId}/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderView checkout(@AuthenticationPrincipal Jwt jwt, @PathVariable Long cartId) {
        return service.checkout(CurrentUser.from(jwt), cartId);
    }

    @GetMapping("/orders")
    public List<OrderSummary> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(CurrentUser.from(jwt));
    }

    @GetMapping("/orders/{orderId}")
    public OrderView get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long orderId) {
        return service.view(CurrentUser.from(jwt), orderId);
    }

    @PostMapping("/orders/{orderId}/cancel")
    public OrderView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable Long orderId) {
        return service.cancel(CurrentUser.from(jwt), orderId);
    }
}