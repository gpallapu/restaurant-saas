package com.restaurantsaas.restaurant_saas;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

public final class TestAuth {

    private TestAuth() {}

    private static RequestPostProcessor user(long tenantId, long userId, String role) {
        return jwt().jwt(j -> j.subject(String.valueOf(userId))
                        .claim("tenantId", tenantId)
                        .claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    public static RequestPostProcessor admin(long tenantId) {
        return user(tenantId, TestUsers.adminId(tenantId), "RESTAURANT_ADMIN");
    }

    public static RequestPostProcessor customer(long tenantId) {
        return user(tenantId, TestUsers.customerId(tenantId), "CUSTOMER");
    }

    public static RequestPostProcessor otherCustomer(long tenantId) {
        return user(tenantId, TestUsers.otherCustomerId(tenantId), "CUSTOMER");
    }

    // default for the existing tests: an admin of that tenant
    public static RequestPostProcessor tenant(long tenantId) {
        return admin(tenantId);
    }
}