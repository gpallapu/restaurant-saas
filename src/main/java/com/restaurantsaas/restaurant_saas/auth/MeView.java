package com.restaurantsaas.restaurant_saas.auth;

public record MeView(Long userId, String email, String role, Long tenantId,
                     String restaurantName, String restaurantSlug) {}