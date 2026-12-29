package com.restaurantsaas.restaurant_saas.auth;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public class AuthRepository {

    private final JdbcClient jdbc;

    public AuthRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean tenantSlugExists(String slug) {
        return jdbc.sql("SELECT count(*) FROM tenants WHERE slug = :slug")
                .param("slug", slug).query(Integer.class).single() > 0;
    }

    public Long createTenant(String name, String slug) {
        return jdbc.sql("INSERT INTO tenants (name, slug) VALUES (:name, :slug) RETURNING id")
                .param("name", name).param("slug", slug)
                .query(Long.class).single();
    }

    public Optional<Long> findTenantIdBySlug(String slug) {
        return jdbc.sql("SELECT id FROM tenants WHERE slug = :slug")
                .param("slug", slug).query(Long.class).optional();
    }

    public boolean emailExists(Long tenantId, String email) {
        return jdbc.sql("""
                SELECT count(*) FROM users
                WHERE tenant_id = :tenantId AND lower(email) = :email
                """)
                .param("tenantId", tenantId).param("email", email)
                .query(Integer.class).single() > 0;
    }

    public Long createUser(Long tenantId, String email, String passwordHash, String role) {
        return jdbc.sql("""
                INSERT INTO users (tenant_id, email, password_hash, role)
                VALUES (:tenantId, :email, :hash, :role) RETURNING id
                """)
                .param("tenantId", tenantId).param("email", email)
                .param("hash", passwordHash).param("role", role)
                .query(Long.class).single();
    }
    public Optional<LoginUser> findUserForLogin(String slug, String email) {
    return jdbc.sql("""
            SELECT u.id, u.tenant_id, u.email, u.password_hash, u.role
            FROM users u JOIN tenants t ON t.id = u.tenant_id
            WHERE t.slug = :slug AND lower(u.email) = :email
            """)
            .param("slug", slug)
            .param("email", email)
            .query(LoginUser.class)
            .optional();
    }

    public Optional<TenantInfo> findTenant(Long tenantId) {
    return jdbc.sql("SELECT name, slug FROM tenants WHERE id = :id")
            .param("id", tenantId)
            .query(TenantInfo.class)
            .optional();
    }
}