package com.restaurantsaas.restaurant_saas.order;

import com.restaurantsaas.restaurant_saas.tenant.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping("/carts/{cartId}/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderView checkout(@PathVariable Long cartId) {
        return service.checkout(TenantContext.get(), cartId);
    }

    @GetMapping("/orders/{orderId}")
    public OrderView get(@PathVariable Long orderId) {
        return service.view(TenantContext.get(), orderId);
    }

    @PostMapping("/orders/{orderId}/cancel")
    public OrderView cancel(@PathVariable Long orderId) {
        return service.cancel(TenantContext.get(), orderId);
    }
}