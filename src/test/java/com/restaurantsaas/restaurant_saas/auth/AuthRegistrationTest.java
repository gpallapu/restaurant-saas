package com.restaurantsaas.restaurant_saas.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
// plus the AutoConfigureMockMvc import that works in TenantIsolationTest

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthRegistrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired PasswordEncoder encoder;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM users WHERE tenant_id IN (SELECT id FROM tenants WHERE name LIKE 'TEST-%')").update();
        jdbc.sql("DELETE FROM tenants WHERE name LIKE 'TEST-%'").update();
    }

    private ResultActions registerRestaurant(String name, String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/register-restaurant")
                .contentType(MediaType.APPLICATION_JSON)
                .content(String.format(
                        "{\"restaurantName\":\"%s\",\"email\":\"%s\",\"password\":\"%s\"}",
                        name, email, password)));
    }

    private ResultActions registerCustomer(String slug, String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/register-customer")
                .contentType(MediaType.APPLICATION_JSON)
                .content(String.format(
                        "{\"tenantSlug\":\"%s\",\"email\":\"%s\",\"password\":\"%s\"}",
                        slug, email, password)));
    }

    @Test
    void restaurant_registration_creates_tenant_and_admin() throws Exception {
        registerRestaurant("TEST-Bistro", "Owner@Test.com", "Secret123!")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("RESTAURANT_ADMIN"))
                .andExpect(jsonPath("$.tenantSlug").value("test-bistro"))
                .andExpect(jsonPath("$.email").value("owner@test.com"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        int admins = jdbc.sql("""
                SELECT count(*) FROM users u JOIN tenants t ON t.id = u.tenant_id
                WHERE t.slug = 'test-bistro' AND u.role = 'RESTAURANT_ADMIN'
                """).query(Integer.class).single();
        assertEquals(1, admins);
    }

    @Test
    void password_is_stored_as_a_bcrypt_hash() throws Exception {
        registerRestaurant("TEST-Bistro", "owner@test.com", "Secret123!")
                .andExpect(status().isCreated());

        String hash = jdbc.sql("SELECT password_hash FROM users WHERE email = 'owner@test.com'")
                .query(String.class).single();
        assertNotEquals("Secret123!", hash);
        assertTrue(hash.startsWith("$2"));
        assertTrue(encoder.matches("Secret123!", hash));
    }

    @Test
    void duplicate_restaurant_is_rejected() throws Exception {
        registerRestaurant("TEST-Bistro", "a@test.com", "Secret123!").andExpect(status().isCreated());
        registerRestaurant("TEST-Bistro", "b@test.com", "Secret123!").andExpect(status().isConflict());
    }

    @Test
    void invalid_input_is_rejected() throws Exception {
        registerRestaurant("TEST-Bistro", "a@test.com", "short").andExpect(status().isBadRequest());
        registerRestaurant("TEST-Bistro", "not-an-email", "Secret123!").andExpect(status().isBadRequest());
    }

    @Test
    void customer_can_register_under_a_restaurant() throws Exception {
        registerRestaurant("TEST-Bistro", "owner@test.com", "Secret123!").andExpect(status().isCreated());
        registerCustomer("test-bistro", "asha@test.com", "Secret123!")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void same_email_is_allowed_in_different_restaurants_but_not_twice_in_one() throws Exception {
        registerRestaurant("TEST-Bistro A", "ownera@test.com", "Secret123!").andExpect(status().isCreated());
        registerRestaurant("TEST-Bistro B", "ownerb@test.com", "Secret123!").andExpect(status().isCreated());

        registerCustomer("test-bistro-a", "asha@test.com", "Secret123!").andExpect(status().isCreated());
        registerCustomer("test-bistro-b", "asha@test.com", "Secret123!").andExpect(status().isCreated());
        registerCustomer("test-bistro-a", "ASHA@test.com", "Secret123!").andExpect(status().isConflict());
    }

    @Test
    void unknown_restaurant_gives_404() throws Exception {
        registerCustomer("no-such-place", "asha@test.com", "Secret123!").andExpect(status().isNotFound());
    }
}