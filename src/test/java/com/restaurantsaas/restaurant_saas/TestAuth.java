package com.restaurantsaas.restaurant_saas;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

public final class TestAuth {

    private TestAuth() {}

    public static RequestPostProcessor admin(long tenantId) {
        return jwt().jwt(j -> j.claim("tenantId", tenantId).claim("role", "RESTAURANT_ADMIN"))
                .authorities(new SimpleGrantedAuthority("ROLE_RESTAURANT_ADMIN"));
    }

    public static RequestPostProcessor customer(long tenantId) {
        return jwt().jwt(j -> j.claim("tenantId", tenantId).claim("role", "CUSTOMER"))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    // default for the existing tests: an admin of that tenant
    public static RequestPostProcessor tenant(long tenantId) {
        return admin(tenantId);
    }
}