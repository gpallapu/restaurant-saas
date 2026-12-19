package com.restaurantsaas.restaurant_saas.menu;

import org.springframework.stereotype.Repository;
import javax.sql.DataSource;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Repository
public class MenuItemJdbcRepository {

    private final DataSource dataSource;   // the pooled connections Spring created

    public MenuItemJdbcRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public List<MenuItem> findByTenantId(Long tenantId) {
        String sql = "SELECT id, tenant_id, name, description, price, available "
                   + "FROM menu_items WHERE tenant_id = ?";
        try (Connection conn = dataSource.getConnection();       // borrow from pool
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tenantId);
            try (ResultSet rs = ps.executeQuery()) {
                List<MenuItem> items = new ArrayList<>();
                while (rs.next()) items.add(map(rs));
                return items;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Query failed", e);
        }                                                         // close() returns it to the pool
    }

    public Optional<MenuItem> findByIdAndTenantId(Long id, Long tenantId) {
        String sql = "SELECT id, tenant_id, name, description, price, available "
                   + "FROM menu_items WHERE id = ? AND tenant_id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.setLong(2, tenantId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Query failed", e);
        }
    }

    public MenuItem save(MenuItem item) {
        String sql = "INSERT INTO menu_items (tenant_id, name, description, price, available) "
                   + "VALUES (?, ?, ?, ?, ?) RETURNING id";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, item.getTenantId());
            ps.setString(2, item.getName());
            ps.setString(3, item.getDescription());
            ps.setBigDecimal(4, item.getPrice());
            ps.setBoolean(5, item.isAvailable());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                item.setId(rs.getLong(1));
                return item;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Insert failed", e);
        }
    }

    private MenuItem map(ResultSet rs) throws SQLException {
        MenuItem m = new MenuItem();
        m.setId(rs.getLong("id"));
        m.setTenantId(rs.getLong("tenant_id"));
        m.setName(rs.getString("name"));
        m.setDescription(rs.getString("description"));
        m.setPrice(rs.getBigDecimal("price"));
        m.setAvailable(rs.getBoolean("available"));
        return m;
    }
}