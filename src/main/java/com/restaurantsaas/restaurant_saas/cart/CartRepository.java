package com.restaurantsaas.restaurant_saas.cart;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public class CartRepository {

    private final JdbcClient jdbc;

    public CartRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Long createCart(Long tenantId, Long userId) {
    return jdbc.sql("INSERT INTO carts (tenant_id, user_id) VALUES (:tenantId, :userId) RETURNING id")
            .param("tenantId", tenantId)
            .param("userId", userId)
            .query(Long.class)
            .single();
    }

    // true only if the cart exists AND belongs to this user
    public boolean cartExists(Long tenantId, Long userId, Long cartId) {
        return jdbc.sql("""
                SELECT count(*) FROM carts
                WHERE id = :cartId AND tenant_id = :tenantId AND user_id = :userId
                """)
                .param("cartId", cartId)
                .param("tenantId", tenantId)
                .param("userId", userId)
                .query(Integer.class)
                .single() == 1;
    }

    // Adds the item or changes its quantity. Returns false if the item does not
    // exist for this tenant or is marked unavailable.
    public boolean setItem(Long tenantId, Long cartId, Long itemId, int quantity) {
        int rows = jdbc.sql("""
                INSERT INTO cart_items (tenant_id, cart_id, menu_item_id, quantity)
                SELECT :tenantId, :cartId, m.id, :quantity
                FROM menu_items m
                WHERE m.id = :itemId AND m.tenant_id = :tenantId AND m.available = TRUE
                ON CONFLICT (cart_id, menu_item_id)
                DO UPDATE SET quantity = :quantity
                """)
                .param("tenantId", tenantId)
                .param("cartId", cartId)
                .param("itemId", itemId)
                .param("quantity", quantity)
                .update();
        return rows == 1;
    }

    public boolean removeItem(Long tenantId, Long cartId, Long itemId) {
        return jdbc.sql("""
                DELETE FROM cart_items
                WHERE tenant_id = :tenantId AND cart_id = :cartId AND menu_item_id = :itemId
                """)
                .param("tenantId", tenantId)
                .param("cartId", cartId)
                .param("itemId", itemId)
                .update() == 1;
    }

    public List<CartLine> findLines(Long tenantId, Long cartId) {
        return jdbc.sql("""
                SELECT ci.menu_item_id, m.name, m.price, ci.quantity,
                       (m.price * ci.quantity) AS line_total,m.available
                FROM cart_items ci
                JOIN menu_items m ON m.id = ci.menu_item_id AND m.tenant_id = ci.tenant_id
                WHERE ci.tenant_id = :tenantId AND ci.cart_id = :cartId
                ORDER BY m.name
                """)
                .param("tenantId", tenantId)
                .param("cartId", cartId)
                .query(CartLine.class)
                .list();
    }

    // The caller's open cart: one that has items wins, otherwise the newest
        public Optional<Long> findLatestCartId(Long tenantId, Long userId) {
            return jdbc.sql("""
                    SELECT c.id FROM carts c
                    WHERE c.tenant_id = :tenantId AND c.user_id = :userId
                    ORDER BY EXISTS (SELECT 1 FROM cart_items ci
                                    WHERE ci.cart_id = c.id AND ci.tenant_id = c.tenant_id) DESC,
                            c.id DESC
                    LIMIT 1
                    """)
                    .param("tenantId", tenantId)
                    .param("userId", userId)
                    .query(Long.class)
                    .optional();
        }
}