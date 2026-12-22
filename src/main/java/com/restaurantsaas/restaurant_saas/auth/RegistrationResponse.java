package com.restaurantsaas.restaurant_saas.auth;

public record RegistrationResponse(Long tenantId, String tenantSlug,
                                   Long userId, String email, String role) {}