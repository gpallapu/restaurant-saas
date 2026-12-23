package com.restaurantsaas.restaurant_saas.auth;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(@NotBlank String tenantSlug,
                           @NotBlank String email,
                           @NotBlank String password) {}