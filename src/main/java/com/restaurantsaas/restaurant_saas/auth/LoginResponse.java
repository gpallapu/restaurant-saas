package com.restaurantsaas.restaurant_saas.auth;

public record LoginResponse(String token, String tokenType, long expiresInSeconds,
                            Long tenantId, String role) {}