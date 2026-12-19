package com.restaurantsaas.restaurant_saas.menu;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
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

    public List<MenuItem> findByTenantId(Long tenantId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM menu_items WHERE tenant_id = :tenantId")
                .param("tenantId", tenantId)
                .query(MenuItem.class)
                .list();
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
}