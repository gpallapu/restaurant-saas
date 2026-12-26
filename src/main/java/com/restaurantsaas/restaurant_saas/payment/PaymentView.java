package com.restaurantsaas.restaurant_saas.payment;

import java.math.BigDecimal;

public record PaymentView(Long paymentId, Long orderId, String status, BigDecimal amount, String currency, String settledVia) {}