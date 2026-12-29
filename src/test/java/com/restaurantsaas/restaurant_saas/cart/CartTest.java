package com.restaurantsaas.restaurant_saas.cart;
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
class CartTest {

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

    private long createItem(String name, String price) throws Exception {
        MvcResult r = mvc.perform(post("/api/menu")
                        .with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"x\",\"price\":" + price + "}"))
                .andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private long createCart() throws Exception {
        MvcResult r = mvc.perform(post("/api/carts").with(TestAuth.tenant(1)))
                .andExpect(status().isCreated()).andReturn();
        long id = ((Number) JsonPath.read(r.getResponse().getContentAsString(), "$.cartId")).longValue();
        cartIds.add(id);
        return id;
    }

    private void putItem(long tenant, long cartId, long itemId, int qty, int expectedStatus) throws Exception {
        mvc.perform(put("/api/carts/" + cartId + "/items/" + itemId)
                         .with(TestAuth.tenant(tenant))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":" + qty + "}"))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void total_is_calculated_correctly() throws Exception {
        long a = createItem("TEST-Dish A", "10.00");
        long b = createItem("TEST-Dish B", "25.50");
        long cart = createCart();

        putItem(1, cart, a, 2, 200);   // 20.00
        putItem(1, cart, b, 3, 200);   // 76.50

        mvc.perform(get("/api/carts/" + cart).with(TestAuth.tenant(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.total").value(96.5));
    }

    @Test
    void other_tenant_cannot_read_or_change_the_cart() throws Exception {
        long a = createItem("TEST-Dish A", "10.00");
        long cart = createCart();
        putItem(1, cart, a, 1, 200);

        mvc.perform(get("/api/carts/" + cart).with(TestAuth.tenant(2)))
                .andExpect(status().isNotFound());
        putItem(2, cart, a, 5, 404);
    }

    @Test
    void invalid_quantity_is_rejected() throws Exception {
        long a = createItem("TEST-Dish A", "10.00");
        long cart = createCart();
        putItem(1, cart, a, 0, 400);
    }

    @Test
    void current_cart_is_the_callers_cart_that_has_items() throws Exception {
        long dish = createItem("TEST-Dish A", "10.00");
        long withItems = createCart();
        putItem(1, withItems, dish, 2, 200);
        createCart();                                    // a newer, empty cart must not hide it

        mvc.perform(get("/api/carts/current").with(TestAuth.tenant(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cartId").value(withItems))
                .andExpect(jsonPath("$.total").value(20.0));
    }

    @Test
    void another_user_has_no_current_cart() throws Exception {
        long dish = createItem("TEST-Dish A", "10.00");
        putItem(1, createCart(), dish, 1, 200);

        mvc.perform(get("/api/carts/current").with(TestAuth.otherCustomer(1)))
                .andExpect(status().isNotFound());
    }
}