package com.restaurantsaas.restaurant_saas.cart;

import com.restaurantsaas.restaurant_saas.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
    public Map<String, Long> create(@AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        return Map.of("cartId", repo.createCart(user.tenantId(), user.id()));
    }

    @PutMapping("/{cartId}/items/{itemId}")
    public CartView setItem(@AuthenticationPrincipal Jwt jwt,
                            @PathVariable Long cartId, @PathVariable Long itemId,
                            @Valid @RequestBody CartItemRequest req) {
        CurrentUser user = CurrentUser.from(jwt);
        requireOwnCart(user, cartId);
        boolean saved;
        try {
            saved = repo.setItem(user.tenantId(), cartId, itemId, req.quantity());
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found");
        }
        if (!saved) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Menu item not available");
        }
        return view(user.tenantId(), cartId);
    }

    @DeleteMapping("/{cartId}/items/{itemId}")
    public CartView removeItem(@AuthenticationPrincipal Jwt jwt,
                               @PathVariable Long cartId, @PathVariable Long itemId) {
        CurrentUser user = CurrentUser.from(jwt);
        requireOwnCart(user, cartId);
        if (!repo.removeItem(user.tenantId(), cartId, itemId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return view(user.tenantId(), cartId);
    }

    @GetMapping("/{cartId}")
    public CartView get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long cartId) {
        CurrentUser user = CurrentUser.from(jwt);
        requireOwnCart(user, cartId);
        return view(user.tenantId(), cartId);
    }

    private void requireOwnCart(CurrentUser user, Long cartId) {
        if (!repo.cartExists(user.tenantId(), user.id(), cartId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found");
        }
    }

    private CartView view(Long tenantId, Long cartId) {
        List<CartLine> lines = repo.findLines(tenantId, cartId);
        BigDecimal total = lines.stream()
                .map(CartLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartView(cartId, lines, total);
    }

    @GetMapping("/current")
    public CartView current(@AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        Long cartId = repo.findLatestCartId(user.tenantId(), user.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No cart"));
        return view(user.tenantId(), cartId);
    }
}