package com.restaurantsaas.restaurant_saas.auth;

import org.springframework.security.oauth2.jwt.Jwt;

public record CurrentUser(Long id, Long tenantId, String role) {

    public static CurrentUser from(Jwt jwt) {
        return new CurrentUser(
                Long.valueOf(jwt.getSubject()),
                ((Number) jwt.getClaim("tenantId")).longValue(),
                jwt.getClaimAsString("role"));
    }

    public boolean isAdmin() {
        return "RESTAURANT_ADMIN".equals(role);
    }
}