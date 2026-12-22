package com.restaurantsaas.restaurant_saas.order;

import java.math.BigDecimal;
import java.util.List;

public record OrderView(Long orderId, String status, BigDecimal total, List<OrderLine> lines) {}