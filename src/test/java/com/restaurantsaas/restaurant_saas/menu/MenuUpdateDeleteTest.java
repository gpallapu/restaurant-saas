package com.restaurantsaas.restaurant_saas.menu;
import com.restaurantsaas.restaurant_saas.TestAuth;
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

import java.util.ArrayList;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class MenuUpdateDeleteTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    private final List<Long> cartIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : cartIds) {
            jdbc.sql("DELETE FROM carts WHERE id = :id").param("id", id).update();
        }
        jdbc.sql("DELETE FROM menu_items WHERE name LIKE 'TEST-%'").update();
    }

    private long createItem(String name) throws Exception {
        MvcResult r = mvc.perform(post("/api/menu").with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"x\",\"price\":10.00}"))
                .andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.id")).longValue();
    }

    @Test
    void update_changes_the_item() throws Exception {
        long id = createItem("TEST-Original");
        mvc.perform(put("/api/menu/" + id).with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Renamed\",\"description\":\"new\",\"price\":12.50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("TEST-Renamed"))
                .andExpect(jsonPath("$.price").value(12.5));
    }

    @Test
    void invalid_price_is_rejected() throws Exception {
        long id = createItem("TEST-Original");
        mvc.perform(put("/api/menu/" + id).with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Original\",\"description\":\"x\",\"price\":-1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void other_tenant_cannot_update_or_delete() throws Exception {
        long id = createItem("TEST-Original");
        mvc.perform(put("/api/menu/" + id).with(TestAuth.tenant(2))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Hacked\",\"description\":\"x\",\"price\":1.00}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/menu/" + id).with(TestAuth.tenant(2)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/menu/" + id).with(TestAuth.tenant(1)))
                .andExpect(jsonPath("$.name").value("TEST-Original"))
                .andExpect(jsonPath("$.available").value(true));
    }

    @Test
    void delete_hides_the_item_but_keeps_it() throws Exception {
        long id = createItem("TEST-Soft");
        mvc.perform(delete("/api/menu/" + id).with(TestAuth.tenant(1)))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/menu").with(TestAuth.tenant(1)))
                .andExpect(jsonPath("$[?(@.name=='TEST-Soft')]").isEmpty());
        mvc.perform(get("/api/menu?includeUnavailable=true").with(TestAuth.tenant(1)))
                .andExpect(jsonPath("$[?(@.name=='TEST-Soft')]").isNotEmpty());
        mvc.perform(get("/api/menu/" + id).with(TestAuth.tenant(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void deleted_item_cannot_be_added_to_a_cart() throws Exception {
        long id = createItem("TEST-Soft");
        mvc.perform(delete("/api/menu/" + id).with(TestAuth.tenant(1)))
                .andExpect(status().isNoContent());

        MvcResult cart = mvc.perform(post("/api/carts").with(TestAuth.tenant(1)))
                .andExpect(status().isCreated()).andReturn();
        long cartId = ((Number) JsonPath.read(
                cart.getResponse().getContentAsString(), "$.cartId")).longValue();
        cartIds.add(cartId);

        mvc.perform(put("/api/carts/" + cartId + "/items/" + id).with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void restore_brings_the_item_back() throws Exception {
        long id = createItem("TEST-Soft");
        mvc.perform(delete("/api/menu/" + id).with(TestAuth.tenant(1)));
        mvc.perform(post("/api/menu/" + id + "/restore").with(TestAuth.tenant(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true));
        mvc.perform(get("/api/menu").with(TestAuth.tenant(1)))
                .andExpect(jsonPath("$[?(@.name=='TEST-Soft')]").isNotEmpty());
    }
}