package com.restaurantsaas.restaurant_saas.payment;

public record StartedPayment(Long paymentId, String provider, String providerOrderId,
                             String publicKey, long amountMinor, String currency) {}