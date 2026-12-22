package com.restaurantsaas.restaurant_saas.menu;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public class MenuItemJdbcClientRepository {

    private static final String COLUMNS =
            "id, tenant_id, name, description, price, available";

    private final JdbcClient jdbc;

    public MenuItemJdbcClientRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<MenuItem> findByTenantId(Long tenantId, boolean includeUnavailable) {
    String sql = "SELECT " + COLUMNS + " FROM menu_items WHERE tenant_id = :tenantId"
            + (includeUnavailable ? "" : " AND available = TRUE")
            + " ORDER BY id";
            return jdbc.sql(sql)
            .param("tenantId", tenantId)
            .query(MenuItem.class)
            .list();
    }

    public List<MenuItem> findByTenantId(Long tenantId) {
        return findByTenantId(tenantId, true);
    }

    public Optional<MenuItem> findByIdAndTenantId(Long id, Long tenantId) {
        return jdbc.sql("SELECT " + COLUMNS
                        + " FROM menu_items WHERE id = :id AND tenant_id = :tenantId")
                .param("id", id)
                .param("tenantId", tenantId)
                .query(MenuItem.class)
                .optional();
    }

    public MenuItem save(MenuItem item) {
        Long id = jdbc.sql("INSERT INTO menu_items "
                        + "(tenant_id, name, description, price, available) "
                        + "VALUES (:tenantId, :name, :description, :price, :available) "
                        + "RETURNING id")
                .param("tenantId", item.getTenantId())
                .param("name", item.getName())
                .param("description", item.getDescription())
                .param("price", item.getPrice())
                .param("available", item.isAvailable())
                .query(Long.class)
                .single();
        item.setId(id);
        return item;
    }

    public Optional<MenuItem> update(Long tenantId, Long id, String name,
                                 String description, BigDecimal price) {
    return jdbc.sql("""
            UPDATE menu_items
            SET name = :name, description = :description, price = :price
            WHERE id = :id AND tenant_id = :tenantId
            RETURNING id, tenant_id, name, description, price, available
            """)
            .param("name", name)
            .param("description", description)
            .param("price", price)
            .param("id", id)
            .param("tenantId", tenantId)
            .query(MenuItem.class)
            .optional();
    }

    // Returns false only if the item does not exist for this tenant.
    // Calling it on an already unavailable item is fine (it stays unavailable).
    public boolean setAvailable(Long tenantId, Long id, boolean available) {
        return jdbc.sql("""
                UPDATE menu_items SET available = :available
                WHERE id = :id AND tenant_id = :tenantId
                """)
                .param("available", available)
                .param("id", id)
                .param("tenantId", tenantId)
                .update() == 1;
    }
}

