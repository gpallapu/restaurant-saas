package com.restaurantsaas.restaurant_saas.menu;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record MenuItemRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 500) String description,
        @NotNull @DecimalMin("0.00") BigDecimal price) {}