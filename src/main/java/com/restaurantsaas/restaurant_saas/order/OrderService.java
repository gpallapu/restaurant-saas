package com.restaurantsaas.restaurant_saas.order;

import com.restaurantsaas.restaurant_saas.cart.CartLine;
import com.restaurantsaas.restaurant_saas.cart.CartRepository;
import com.restaurantsaas.restaurant_saas.inventory.InventoryRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;

@Service
public class OrderService {

    private static final int RESERVATION_MINUTES = 15;

    record OrderHeader(String status, BigDecimal total) {}
    record Released(Long menuItemId, int quantity) {}

    private final JdbcClient jdbc;
    private final CartRepository carts;
    private final InventoryRepository inventory;

    public OrderService(JdbcClient jdbc, CartRepository carts, InventoryRepository inventory) {
        this.jdbc = jdbc;
        this.carts = carts;
        this.inventory = inventory;
    }
    @Transactional
    public OrderView checkout(Long tenantId, Long cartId) {
        System.out.println("CHECKOUT v2 with availability check");
        if (!carts.cartExists(tenantId, cartId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found");
        }
        List<CartLine> lines = carts.findLines(tenantId, cartId);
        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart is empty");
        }
        List<String> unavailable = lines.stream()
        .filter(line -> !line.available())
        .map(CartLine::name)
        .toList();
        if (!unavailable.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No longer available: " + String.join(", ", unavailable));
}
        BigDecimal total = lines.stream()
                .map(CartLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Long orderId = jdbc.sql("""
                INSERT INTO orders (tenant_id, status, total)
                VALUES (:tenantId, 'PENDING', :total) RETURNING id
                """)
                .param("tenantId", tenantId)
                .param("total", total)
                .query(Long.class).single();

        for (CartLine line : lines) {
            jdbc.sql("""
                    INSERT INTO order_items (tenant_id, order_id, menu_item_id, name, unit_price, quantity)
                    VALUES (:tenantId, :orderId, :itemId, :name, :price, :quantity)
                    """)
                    .param("tenantId", tenantId)
                    .param("orderId", orderId)
                    .param("itemId", line.menuItemId())
                    .param("name", line.name())
                    .param("price", line.price())
                    .param("quantity", line.quantity())
                    .update();

            boolean reserved = inventory.reserve(tenantId, line.menuItemId(), line.quantity());
            if (!reserved) {
                // a RuntimeException makes Spring roll back everything done so far
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Not enough stock for " + line.name());
            }

            jdbc.sql("""
                    INSERT INTO reservations (tenant_id, order_id, menu_item_id, quantity, status, expires_at)
                    VALUES (:tenantId, :orderId, :itemId, :quantity, 'RESERVED',
                            now() + :minutes * interval '1 minute')
                    """)
                    .param("tenantId", tenantId)
                    .param("orderId", orderId)
                    .param("itemId", line.menuItemId())
                    .param("quantity", line.quantity())
                    .param("minutes", RESERVATION_MINUTES)
                    .update();
        }

        jdbc.sql("DELETE FROM carts WHERE id = :cartId AND tenant_id = :tenantId")
                .param("cartId", cartId)
                .param("tenantId", tenantId)
                .update();
        
        return view(tenantId, orderId);
    }

    public OrderView view(Long tenantId, Long orderId) {
        OrderHeader header = jdbc.sql("""
                SELECT status, total FROM orders
                WHERE id = :orderId AND tenant_id = :tenantId
                """)
                .param("orderId", orderId)
                .param("tenantId", tenantId)
                .query(OrderHeader.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

        List<OrderLine> lines = jdbc.sql("""
                SELECT name, unit_price, quantity FROM order_items
                WHERE order_id = :orderId AND tenant_id = :tenantId ORDER BY name
                """)
                .param("orderId", orderId)
                .param("tenantId", tenantId)
                .query(OrderLine.class).list();

        return new OrderView(orderId, header.status(), header.total(), lines);
    }

    @Transactional
    public OrderView cancel(Long tenantId, Long orderId) {
        if (!doCancel(tenantId, orderId)) {
            boolean exists = jdbc.sql("""
                    SELECT count(*) FROM orders WHERE id = :orderId AND tenant_id = :tenantId
                    """)
                    .param("orderId", orderId)
                    .param("tenantId", tenantId)
                    .query(Integer.class).single() == 1;
            throw new ResponseStatusException(exists ? HttpStatus.CONFLICT : HttpStatus.NOT_FOUND,
                    exists ? "Only pending orders can be cancelled" : "Order not found");
        }
        return view(tenantId, orderId);
    }
    
    // Used by the expiry job
    @Transactional
    public boolean cancelIfPending(Long tenantId, Long orderId) {
        return doCancel(tenantId, orderId);
    }

    private boolean doCancel(Long tenantId, Long orderId) {
        // Guard 1: only a PENDING order can be cancelled, and only once
        int changed = jdbc.sql("""
                UPDATE orders SET status = 'CANCELLED'
                WHERE id = :orderId AND tenant_id = :tenantId AND status = 'PENDING'
                """)
                .param("orderId", orderId)
                .param("tenantId", tenantId)
                .update();
        if (changed == 0) {
            return false;
        }
        // Guard 2: each reservation is released only while it is still RESERVED
        List<Released> released = jdbc.sql("""
                UPDATE reservations SET status = 'RELEASED'
                WHERE tenant_id = :tenantId AND order_id = :orderId AND status = 'RESERVED'
                RETURNING menu_item_id, quantity
                """)
                .param("tenantId", tenantId)
                .param("orderId", orderId)
                .query(Released.class).list();
        for (Released r : released) {
            inventory.release(tenantId, r.menuItemId(), r.quantity());
        }
        return true;
    }
}