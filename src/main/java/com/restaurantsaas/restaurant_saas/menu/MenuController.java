package com.restaurantsaas.restaurant_saas.menu;

import com.restaurantsaas.restaurant_saas.tenant.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@RestController
@RequestMapping("/api/menu")
public class MenuController {

    private final MenuItemJdbcClientRepository repo;

    public MenuController(MenuItemJdbcClientRepository repo) {
        this.repo = repo;
    }

    @GetMapping
    public List<MenuItem> list(@RequestParam(defaultValue = "false") boolean includeUnavailable) {
        return repo.findByTenantId(TenantContext.get(), includeUnavailable);
    }

    @GetMapping("/{id}")
    public MenuItem get(@PathVariable Long id) {
        return repo.findByIdAndTenantId(id, TenantContext.get())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MenuItem create(@Valid @RequestBody MenuItemRequest req) {
        MenuItem item = new MenuItem();
        item.setTenantId(TenantContext.get());
        item.setName(req.name());
        item.setDescription(req.description());
        item.setPrice(req.price());
        return repo.save(item);
    }

    @PutMapping("/{id}")
    public MenuItem update(@PathVariable Long id, @Valid @RequestBody MenuItemRequest req) {
        return repo.update(TenantContext.get(), id, req.name(), req.description(), req.price())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        if (!repo.setAvailable(TenantContext.get(), id, false)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    @PostMapping("/{id}/restore")
    public MenuItem restore(@PathVariable Long id) {
        Long tenantId = TenantContext.get();
        if (!repo.setAvailable(tenantId, id, true)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return repo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}