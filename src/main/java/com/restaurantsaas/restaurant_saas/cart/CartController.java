package com.restaurantsaas.restaurant_saas.cart;

import com.restaurantsaas.restaurant_saas.tenant.TenantContext;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/carts")
public class CartController {

    private final CartRepository repo;

    public CartController(CartRepository repo) {
        this.repo = repo;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> create() {
        return Map.of("cartId", repo.createCart(TenantContext.get()));
    }

    @PutMapping("/{cartId}/items/{itemId}")
    public CartView setItem(@PathVariable Long cartId, @PathVariable Long itemId,
                            @Valid @RequestBody CartItemRequest req) {
        Long tenantId = TenantContext.get();
        boolean saved;
        try {
            saved = repo.setItem(tenantId, cartId, itemId, req.quantity());
        } catch (DataIntegrityViolationException e) {
            // the cart does not exist for this tenant
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found");
        }
        if (!saved) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Menu item not available");
        }
        return view(tenantId, cartId);
    }

    @DeleteMapping("/{cartId}/items/{itemId}")
    public CartView removeItem(@PathVariable Long cartId, @PathVariable Long itemId) {
        Long tenantId = TenantContext.get();
        if (!repo.removeItem(tenantId, cartId, itemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return view(tenantId, cartId);
    }

    @GetMapping("/{cartId}")
    public CartView get(@PathVariable Long cartId) {
        Long tenantId = TenantContext.get();
        if (!repo.cartExists(tenantId, cartId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return view(tenantId, cartId);
    }

    private CartView view(Long tenantId, Long cartId) {
        List<CartLine> lines = repo.findLines(tenantId, cartId);
        BigDecimal total = lines.stream()
                .map(CartLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartView(cartId, lines, total);
    }
}