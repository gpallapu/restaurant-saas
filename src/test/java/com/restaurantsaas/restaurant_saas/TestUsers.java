package com.restaurantsaas.restaurant_saas;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

// Creates fixed users for tenants 1 and 2 when the test context starts.
// Lives in the test source tree only, so it never exists in the real application.
@Component
public class TestUsers {

    public static long adminId(long tenantId)         { return 900_000 + tenantId; }
    public static long customerId(long tenantId)      { return 910_000 + tenantId; }
    public static long otherCustomerId(long tenantId) { return 920_000 + tenantId; }

    public TestUsers(JdbcClient jdbc) {
        for (long tenantId : new long[]{1, 2}) {
            insert(jdbc, adminId(tenantId), tenantId, "RESTAURANT_ADMIN");
            insert(jdbc, customerId(tenantId), tenantId, "CUSTOMER");
            insert(jdbc, otherCustomerId(tenantId), tenantId, "CUSTOMER");
        }
    }

    private static void insert(JdbcClient jdbc, long id, long tenantId, String role) {
        jdbc.sql("""
                INSERT INTO users (id, tenant_id, email, password_hash, role)
                OVERRIDING SYSTEM VALUE
                VALUES (:id, :tenantId, :email, 'not-a-real-hash', :role)
                ON CONFLICT DO NOTHING
                """)
                .param("id", id)
                .param("tenantId", tenantId)
                .param("email", "test-user-" + id + "@test.local")
                .param("role", role)
                .update();
    }
}