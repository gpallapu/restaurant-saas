package com.restaurantsaas.restaurant_saas.menu;

import com.jayway.jsonpath.JsonPath;
import com.restaurantsaas.restaurant_saas.TestAuth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TenantIsolationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM menu_items WHERE name LIKE 'TEST-%'").update();
    }

    private long createItemAsTenant1() throws Exception {
        String body = """
                {"name":"TEST-Isolation Dish","description":"x","price":10.00}""";
        MvcResult result = mvc.perform(post("/api/menu")
                        .with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    @Test
    void owner_tenant_sees_its_own_item() throws Exception {
        createItemAsTenant1();
        mvc.perform(get("/api/menu").with(TestAuth.tenant(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='TEST-Isolation Dish')]").isNotEmpty());
    }

    @Test
    void other_tenant_cannot_list_the_item() throws Exception {
        createItemAsTenant1();
        mvc.perform(get("/api/menu").with(TestAuth.tenant(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='TEST-Isolation Dish')]").isEmpty());
    }

    @Test
    void other_tenant_gets_404_when_asking_by_id() throws Exception {
        long id = createItemAsTenant1();
        mvc.perform(get("/api/menu/" + id).with(TestAuth.tenant(2)))
                .andExpect(status().isNotFound());
    }

    @Test
    void request_without_a_token_is_rejected() throws Exception {
         mvc.perform(get("/api/menu")).andExpect(status().isUnauthorized());
    }
}