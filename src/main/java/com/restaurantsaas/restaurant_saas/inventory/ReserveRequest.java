package com.restaurantsaas.restaurant_saas.inventory;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReserveRequest(@NotNull @Min(1) Integer quantity) {}