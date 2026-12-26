package com.restaurantsaas.restaurant_saas.payment;

// Which of the three paths reported the outcome of a payment
public enum SettleSource {
    BROWSER, WEBHOOK, RECONCILE
}