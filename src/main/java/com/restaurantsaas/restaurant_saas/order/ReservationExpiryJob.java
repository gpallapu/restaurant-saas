package com.restaurantsaas.restaurant_saas.order;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
public class ReservationExpiryJob {

    record ExpiredOrder(Long tenantId, Long orderId) {}

    private final JdbcClient jdbc;
    private final OrderService orders;

    public ReservationExpiryJob(JdbcClient jdbc, OrderService orders) {
        this.jdbc = jdbc;
        this.orders = orders;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    public void releaseExpired() {
        List<ExpiredOrder> expired = jdbc.sql("""
                SELECT DISTINCT tenant_id, order_id FROM reservations
                WHERE status = 'RESERVED' AND expires_at < now()
                """)
                .query(ExpiredOrder.class).list();
        for (ExpiredOrder e : expired) {
            orders.cancelIfPending(e.tenantId(), e.orderId());
        }
    }
}