package com.restaurantsaas.restaurant_saas.inventory;

import com.jayway.jsonpath.JsonPath;
import com.restaurantsaas.restaurant_saas.TestAuth;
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

import java.util.ArrayList;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class FrontendSupportTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    private final List<Long> itemIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : itemIds) {
            jdbc.sql("DELETE FROM inventory WHERE menu_item_id = :id").param("id", id).update();
            jdbc.sql("DELETE FROM menu_items WHERE id = :id").param("id", id).update();
        }
    }

    private long dishWithStock(int quantity) throws Exception {
        MvcResult r = mvc.perform(post("/api/menu").with(TestAuth.admin(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Stock\",\"description\":\"x\",\"price\":10.00}"))
                .andExpect(status().isCreated()).andReturn();
        long id = ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.id")).longValue();
        itemIds.add(id);
        mvc.perform(put("/api/inventory/" + id).with(TestAuth.admin(1))
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":" + quantity + "}"))
                .andExpect(status().isOk());
        return id;
    }

    @Test
    void an_admin_sees_the_stock_of_their_own_dishes_only() throws Exception {
        long id = dishWithStock(7);
        String mine = "$[?(@.menuItemId == " + id + ")]";

        mvc.perform(get("/api/inventory").with(TestAuth.admin(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(mine + ".quantity").value(7));
        mvc.perform(get("/api/inventory").with(TestAuth.admin(2)))
                .andExpect(jsonPath(mine).isEmpty());
    }

    @Test
    void a_customer_cannot_list_stock() throws Exception {
        mvc.perform(get("/api/inventory").with(TestAuth.customer(1))).andExpect(status().isForbidden());
    }

    @Test
    void me_describes_the_caller_and_the_restaurant() throws Exception {
        mvc.perform(get("/api/me").with(TestAuth.customer(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.tenantId").value(1))
                .andExpect(jsonPath("$.restaurantName").isNotEmpty())
                .andExpect(jsonPath("$.restaurantSlug").isNotEmpty());
    }

    @Test
    void me_needs_a_login() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }
}