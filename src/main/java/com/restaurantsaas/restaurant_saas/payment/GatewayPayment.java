package com.restaurantsaas.restaurant_saas.payment;

// status uses the gateway's words: "captured", "failed", "authorized"
public record GatewayPayment(String providerPaymentId, String providerOrderId,
                             String status, long amountMinor, String currency) {}