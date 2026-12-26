package com.restaurantsaas.restaurant_saas.payment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.List;

// Safety net: if neither the browser nor a webhook reported a payment, ask the gateway ourselves
@Component
public class PaymentReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliationJob.class);

    private final JdbcClient jdbc;
    private final PaymentGateway gateway;
    private final PaymentService payments;

    public PaymentReconciliationJob(JdbcClient jdbc, PaymentGateway gateway, PaymentService payments) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.payments = payments;
    }

    @Scheduled(initialDelay = 60_000, fixedDelayString = "${app.payment.reconcile-ms:120000}")
    public void reconcile() {
        List<String> open = jdbc.sql("""
                SELECT provider_order_id FROM payments
                WHERE method = :method AND status IN ('CREATED', 'FAILED')
                  AND created_at < now() - interval '30 seconds'
                  AND created_at > now() - interval '1 day'
                """)
                .param("method", gateway.name())
                .query(String.class).list();
        for (String providerOrderId : open) {
            try {
                for (GatewayPayment gp : gateway.fetchPaymentsForOrder(providerOrderId)) {
                    if ("captured".equals(gp.status())) {
                        payments.settle(providerOrderId, gp , SettleSource.RECONCILE);
                    }
                }
            } catch (RuntimeException e) {
                log.warn("Could not reconcile {}: {}", providerOrderId, e.getMessage());
            }
        }
    }
}