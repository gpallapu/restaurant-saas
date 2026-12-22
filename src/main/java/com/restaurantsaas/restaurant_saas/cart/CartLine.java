package com.restaurantsaas.restaurant_saas.cart;

import java.math.BigDecimal;

public record CartLine(Long menuItemId, String name, BigDecimal price,
                       int quantity, BigDecimal lineTotal, boolean available) {}