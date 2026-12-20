package com.restaurantsaas.restaurant_saas.cart;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CartItemRequest(@NotNull @Min(1) Integer quantity) {}