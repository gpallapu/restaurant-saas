package com.restaurantsaas.restaurant_saas.auth;

public record LoginUser(Long id, Long tenantId, String email, String passwordHash, String role) {}