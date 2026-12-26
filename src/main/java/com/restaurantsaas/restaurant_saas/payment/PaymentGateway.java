package com.restaurantsaas.restaurant_saas.payment;
import java.util.List;

public interface PaymentGateway {

    String name();                                   // stored in payments.method

    // Ask the gateway to prepare a payment of this amount (in paise)
    GatewayOrder createOrder(String receipt, long amountMinor, String currency);

    // Check the signature the browser sends back after paying
    boolean verifyBrowserConfirmation(String providerOrderId, String providerPaymentId, String signature);

    // Ask the gateway what really happened to this payment
    GatewayPayment fetchPayment(String providerPaymentId);

    // The signature of a webhook is computed over the exact raw text received
    boolean verifyWebhookSignature(String rawBody, String signature);

    // Returns the gateway's refund id
    String refund(String providerPaymentId, long amountMinor);

    // Used by the reconciliation job when a webhook never arrived
    List<GatewayPayment> fetchPaymentsForOrder(String providerOrderId);
}