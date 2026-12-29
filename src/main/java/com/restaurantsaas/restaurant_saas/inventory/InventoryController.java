package com.restaurantsaas.restaurant_saas.inventory;

import com.restaurantsaas.restaurant_saas.tenant.TenantContext;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.List;


@RestController

@RequestMapping("/api/inventory")
public class InventoryController {

    private final InventoryRepository repo;

    public InventoryController(InventoryRepository repo) {
        this.repo = repo;
    }

    @PutMapping("/{itemId}")
    public Map<String, Object> setStock(@PathVariable Long itemId,
                                        @Valid @RequestBody StockRequest req) {
        try {
            repo.setStock(TenantContext.get(), itemId, req.quantity());
        } catch (DataIntegrityViolationException e) {
            // the item doesn't exist for this tenant
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Menu item not found");
        }
        return Map.of("menuItemId", itemId, "quantity", req.quantity());
    }

    @GetMapping("/{itemId}")
    public Map<String, Object> getStock(@PathVariable Long itemId) {
        int quantity = repo.findQuantity(TenantContext.get(), itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return Map.of("menuItemId", itemId, "quantity", quantity);
    }

    @PostMapping("/{itemId}/reserve")
    public Map<String, Object> reserve(@PathVariable Long itemId,
                                       @Valid @RequestBody ReserveRequest req) {
        boolean reserved = repo.reserve(TenantContext.get(), itemId, req.quantity());
        if (!reserved) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Not enough stock");
        }
        return Map.of("menuItemId", itemId, "reserved", req.quantity());
    }

    @GetMapping
    public List<StockLine> list() {
        return repo.findAll(TenantContext.get());
    }
}