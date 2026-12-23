package com.restaurantsaas.restaurant_saas.auth;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
// plus the AutoConfigureMockMvc import that works in TenantIsolationTest

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM menu_items WHERE tenant_id IN (SELECT id FROM tenants WHERE name LIKE 'TEST-%')").update();
        jdbc.sql("DELETE FROM users WHERE tenant_id IN (SELECT id FROM tenants WHERE name LIKE 'TEST-%')").update();
        jdbc.sql("DELETE FROM tenants WHERE name LIKE 'TEST-%'").update();
    }

    private void registerRestaurant(String name, String email) throws Exception {
        mvc.perform(post("/api/auth/register-restaurant").contentType(MediaType.APPLICATION_JSON)
                .content("{\"restaurantName\":\"" + name + "\",\"email\":\"" + email
                        + "\",\"password\":\"Secret123!\"}"))
                .andExpect(status().isCreated());
    }

    private String login(String slug, String email, String password, int expectedStatus) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantSlug\":\"" + slug + "\",\"email\":\"" + email
                        + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().is(expectedStatus)).andReturn();
        return expectedStatus == 200
                ? JsonPath.read(r.getResponse().getContentAsString(), "$.token") : null;
    }

    private String adminToken(String name, String slug, String email) throws Exception {
        registerRestaurant(name, email);
        return login(slug, email, "Secret123!", 200);
    }

    @Test
    void request_without_a_token_is_401() throws Exception {
        mvc.perform(get("/api/menu")).andExpect(status().isUnauthorized());
    }

    @Test
    void login_token_works_and_belongs_to_the_new_restaurant() throws Exception {
        String token = adminToken("TEST-Alpha", "test-alpha", "owner@alpha.com");
        mvc.perform(get("/api/menu").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void wrong_password_and_unknown_user_are_both_401() throws Exception {
        adminToken("TEST-Alpha", "test-alpha", "owner@alpha.com");
        login("test-alpha", "owner@alpha.com", "wrong-password", 401);
        login("test-alpha", "nobody@alpha.com", "Secret123!", 401);
        login("no-such-restaurant", "owner@alpha.com", "Secret123!", 401);
    }

    @Test
    void tampered_token_is_rejected() throws Exception {
        String token = adminToken("TEST-Alpha", "test-alpha", "owner@alpha.com");
        String tampered = token.substring(0, token.length() - 3)
                + (token.endsWith("AAA") ? "BBB" : "AAA");
        mvc.perform(get("/api/menu").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customer_can_read_the_menu_but_not_change_it() throws Exception {
        adminToken("TEST-Alpha", "test-alpha", "owner@alpha.com");
        mvc.perform(post("/api/auth/register-customer").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tenantSlug\":\"test-alpha\",\"email\":\"asha@alpha.com\",\"password\":\"Secret123!\"}"))
                .andExpect(status().isCreated());
        String customer = login("test-alpha", "asha@alpha.com", "Secret123!", 200);

        mvc.perform(get("/api/menu").header("Authorization", "Bearer " + customer))
                .andExpect(status().isOk());
        mvc.perform(post("/api/menu").header("Authorization", "Bearer " + customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Dish\",\"description\":\"x\",\"price\":10.00}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_of_one_restaurant_cannot_see_another_restaurants_menu() throws Exception {
        String alpha = adminToken("TEST-Alpha", "test-alpha", "owner@alpha.com");
        String beta = adminToken("TEST-Beta", "test-beta", "owner@beta.com");

        mvc.perform(post("/api/menu").header("Authorization", "Bearer " + alpha)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Alpha Dish\",\"description\":\"x\",\"price\":10.00}"))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/menu").header("Authorization", "Bearer " + alpha))
                .andExpect(jsonPath("$[?(@.name=='TEST-Alpha Dish')]").isNotEmpty());
        mvc.perform(get("/api/menu").header("Authorization", "Bearer " + beta))
                .andExpect(jsonPath("$[?(@.name=='TEST-Alpha Dish')]").isEmpty());
    }
}