package com.restaurantsaas.restaurant_saas.order;

import java.math.BigDecimal;

public record OrderSummary(Long orderId, String status, BigDecimal total) {}