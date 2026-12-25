package com.restaurantsaas.restaurant_saas.payment;

import jakarta.validation.constraints.NotBlank;

public record ConfirmRequest(@NotBlank String providerPaymentId, @NotBlank String signature) {}