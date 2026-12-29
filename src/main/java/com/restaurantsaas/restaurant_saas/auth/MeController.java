package com.restaurantsaas.restaurant_saas.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class MeController {

    private final AuthRepository repo;

    public MeController(AuthRepository repo) {
        this.repo = repo;
    }

    @GetMapping("/me")
    public MeView me(@AuthenticationPrincipal Jwt jwt) {
        CurrentUser user = CurrentUser.from(jwt);
        TenantInfo tenant = repo.findTenant(user.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return new MeView(user.id(), jwt.getClaimAsString("email"), user.role(),
                user.tenantId(), tenant.name(), tenant.slug());
    }
}