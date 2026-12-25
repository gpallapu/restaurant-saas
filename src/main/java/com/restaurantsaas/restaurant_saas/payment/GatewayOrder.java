package com.restaurantsaas.restaurant_saas.payment;

public record GatewayOrder(String providerOrderId, String publicKey) {}