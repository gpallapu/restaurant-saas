package com.restaurantsaas.restaurant_saas.payment;

public interface PaymentGateway {

    String name();                                   // stored in payments.method

    // Ask the gateway to prepare a payment of this amount (in paise)
    GatewayOrder createOrder(String receipt, long amountMinor, String currency);

    // Check the signature the browser sends back after paying
    boolean verifyBrowserConfirmation(String providerOrderId, String providerPaymentId, String signature);

    // Ask the gateway what really happened to this payment
    GatewayPayment fetchPayment(String providerPaymentId);
}