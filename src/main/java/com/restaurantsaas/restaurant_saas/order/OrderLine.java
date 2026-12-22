package com.restaurantsaas.restaurant_saas.order;

import java.math.BigDecimal;

public record OrderLine(String name, BigDecimal unitPrice, int quantity) {}