package com.restaurantsaas.restaurant_saas.inventory;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.util.List;

@Repository
public class InventoryRepository {

    private final JdbcClient jdbc;

    public InventoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // Insert the row if it doesn't exist, otherwise overwrite the quantity
    public void setStock(Long tenantId, Long itemId, int quantity) {
        jdbc.sql("""
                INSERT INTO inventory (tenant_id, menu_item_id, quantity)
                VALUES (:tenantId, :itemId, :quantity)
                ON CONFLICT (tenant_id, menu_item_id)
                DO UPDATE SET quantity = :quantity, updated_at = now()
                """)
            .param("tenantId", tenantId)
            .param("itemId", itemId)
            .param("quantity", quantity)
            .update();
    }

    public Optional<Integer> findQuantity(Long tenantId, Long itemId) {
        return jdbc.sql("""
                SELECT quantity FROM inventory
                WHERE tenant_id = :tenantId AND menu_item_id = :itemId
                """)
            .param("tenantId", tenantId)
            .param("itemId", itemId)
            .query(Integer.class)
            .optional();
    }

    // The important one: check and change in ONE atomic statement.
    // Returns true if the stock was reduced, false if there wasn't enough.
    public boolean reserve(Long tenantId, Long itemId, int quantity) {
        int rows = jdbc.sql("""
                UPDATE inventory
                SET quantity = quantity - :quantity, updated_at = now()
                WHERE tenant_id = :tenantId
                  AND menu_item_id = :itemId
                  AND quantity >= :quantity
                """)
            .param("tenantId", tenantId)
            .param("itemId", itemId)
            .param("quantity", quantity)
            .update();
        return rows == 1;
    }

    // Used later when a payment fails or an order is cancelled
    public void release(Long tenantId, Long itemId, int quantity) {
        jdbc.sql("""
                UPDATE inventory
                SET quantity = quantity + :quantity, updated_at = now()
                WHERE tenant_id = :tenantId AND menu_item_id = :itemId
                """)
            .param("tenantId", tenantId)
            .param("itemId", itemId)
            .param("quantity", quantity)
            .update();
    }


    public List<StockLine> findAll(Long tenantId) {
    return jdbc.sql("SELECT menu_item_id, quantity FROM inventory WHERE tenant_id = :tenantId ORDER BY menu_item_id")
            .param("tenantId", tenantId)
            .query(StockLine.class)
            .list();
    }
}