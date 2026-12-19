package com.restaurantsaas.restaurant_saas.raw;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class RawJdbcDemo {

    private static final String URL = "jdbc:postgresql://localhost:5432/restaurant";
    private static final String USER = "app";
    private static final String PASSWORD = "app_dev_password";

    // What Hibernate does for you: one object per row
    record Item(long id, long tenantId, String name, String description,
                BigDecimal price, boolean available) {}

    public static void main(String[] args) throws SQLException {
        // What HikariCP does for you: manage connections. Here we open one by hand.
        try (Connection conn = DriverManager.getConnection(URL, USER, PASSWORD)) {

            long id = insert(conn, 1L, "Raw Jdbc Dosa", "Inserted without Spring",
                    new BigDecimal("99.00"));
            System.out.println("Inserted id = " + id);

            System.out.println("Tenant 1 sees: " + findByTenantId(conn, 1L));
            System.out.println("Tenant 2 sees: " + findByTenantId(conn, 2L));
            System.out.println("Tenant 2 asks for id " + id + ": "
                    + findByIdAndTenantId(conn, id, 2L));
        }
    }

    // Equivalent of repo.save(item)
    static long insert(Connection conn, long tenantId, String name,
                       String description, BigDecimal price) throws SQLException {
        String sql = "INSERT INTO menu_items (tenant_id, name, description, price, available) "
                   + "VALUES (?, ?, ?, ?, ?) RETURNING id";
        conn.setAutoCommit(false);              // start a transaction by hand
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tenantId);
            ps.setString(2, name);
            ps.setString(3, description);
            ps.setBigDecimal(4, price);
            ps.setBoolean(5, true);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                long id = rs.getLong(1);        // the generated id
                conn.commit();                  // what @Transactional does for you
                return id;
            }
        } catch (SQLException e) {
            conn.rollback();                    // and the rollback on failure
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // Equivalent of repo.findByTenantId(tenantId)
    static List<Item> findByTenantId(Connection conn, long tenantId) throws SQLException {
        String sql = "SELECT id, tenant_id, name, description, price, available "
                   + "FROM menu_items WHERE tenant_id = ?";
        List<Item> items = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tenantId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(map(rs));
                }
            }
        }
        return items;
    }

    // Equivalent of repo.findByIdAndTenantId(id, tenantId)
    static Optional<Item> findByIdAndTenantId(Connection conn, long id, long tenantId)
            throws SQLException {
        String sql = "SELECT id, tenant_id, name, description, price, available "
                   + "FROM menu_items WHERE id = ? AND tenant_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.setLong(2, tenantId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        }
    }

    // What Hibernate does for you: row to object mapping
    private static Item map(ResultSet rs) throws SQLException {
        return new Item(
                rs.getLong("id"),
                rs.getLong("tenant_id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getBigDecimal("price"),
                rs.getBoolean("available"));
    }
}