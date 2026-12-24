package com.restaurantsaas.restaurant_saas.order;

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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
// plus the AutoConfigureMockMvc import that works in TenantIsolationTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class OwnershipTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    private final List<Long> itemIds = new ArrayList<>();
    private final List<Long> cartIds = new ArrayList<>();
    private final List<Long> orderIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : orderIds) {
            jdbc.sql("DELETE FROM orders WHERE id = :id").param("id", id).update();
        }
        for (Long id : cartIds) {
            jdbc.sql("DELETE FROM carts WHERE id = :id").param("id", id).update();
        }
        for (Long id : itemIds) {
            jdbc.sql("DELETE FROM inventory WHERE menu_item_id = :id").param("id", id).update();
            jdbc.sql("DELETE FROM menu_items WHERE id = :id").param("id", id).update();
        }
    }

    private long idFrom(MvcResult r, String path) throws Exception {
        return ((Number) JsonPath.read(r.getResponse().getContentAsString(), path)).longValue();
    }

    private long createItemWithStock(int stock) throws Exception {
        MvcResult r = mvc.perform(post("/api/menu").with(TestAuth.admin(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Owned\",\"description\":\"x\",\"price\":10.00}"))
                .andExpect(status().isCreated()).andReturn();
        long id = idFrom(r, "$.id");
        itemIds.add(id);
        mvc.perform(put("/api/inventory/" + id).with(TestAuth.admin(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":" + stock + "}"))
                .andExpect(status().isOk());
        return id;
    }

    private long cartWithItem(RequestPostProcessor owner, long itemId) throws Exception {
        MvcResult r = mvc.perform(post("/api/carts").with(owner))
                .andExpect(status().isCreated()).andReturn();
        long cartId = idFrom(r, "$.cartId");
        cartIds.add(cartId);
        mvc.perform(put("/api/carts/" + cartId + "/items/" + itemId).with(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isOk());
        return cartId;
    }

    private long orderFrom(RequestPostProcessor owner, long cartId) throws Exception {
        MvcResult r = mvc.perform(post("/api/carts/" + cartId + "/checkout").with(owner))
                .andExpect(status().isCreated()).andReturn();
        long orderId = idFrom(r, "$.orderId");
        orderIds.add(orderId);
        return orderId;
    }

    private int stock(long itemId) {
        return jdbc.sql("SELECT quantity FROM inventory WHERE menu_item_id = :id AND tenant_id = 1")
                .param("id", itemId).query(Integer.class).single();
    }

    @Test
    void another_customer_cannot_see_or_change_my_cart() throws Exception {
        long item = createItemWithStock(10);
        long cart = cartWithItem(TestAuth.customer(1), item);

        mvc.perform(get("/api/carts/" + cart).with(TestAuth.customer(1))).andExpect(status().isOk());
        mvc.perform(get("/api/carts/" + cart).with(TestAuth.otherCustomer(1))).andExpect(status().isNotFound());
        mvc.perform(put("/api/carts/" + cart + "/items/" + item).with(TestAuth.otherCustomer(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":5}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/carts/" + cart + "/items/" + item).with(TestAuth.otherCustomer(1)))
                .andExpect(status().isNotFound());
    }

    @Test
    void another_customer_cannot_check_out_my_cart() throws Exception {
        long item = createItemWithStock(10);
        long cart = cartWithItem(TestAuth.customer(1), item);

        mvc.perform(post("/api/carts/" + cart + "/checkout").with(TestAuth.otherCustomer(1)))
                .andExpect(status().isNotFound());
        assertEquals(10, stock(item));
    }

    @Test
    void customers_see_only_their_own_orders_and_admins_see_all() throws Exception {
        long item = createItemWithStock(10);
        long order = orderFrom(TestAuth.customer(1), cartWithItem(TestAuth.customer(1), item));

        mvc.perform(get("/api/orders/" + order).with(TestAuth.customer(1))).andExpect(status().isOk());
        mvc.perform(get("/api/orders/" + order).with(TestAuth.otherCustomer(1))).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/" + order).with(TestAuth.admin(1))).andExpect(status().isOk());
        mvc.perform(get("/api/orders/" + order).with(TestAuth.admin(2))).andExpect(status().isNotFound());

        String owned = "$[?(@.orderId == " + order + ")]";
        mvc.perform(get("/api/orders").with(TestAuth.customer(1))).andExpect(jsonPath(owned).isNotEmpty());
        mvc.perform(get("/api/orders").with(TestAuth.otherCustomer(1))).andExpect(jsonPath(owned).isEmpty());
        mvc.perform(get("/api/orders").with(TestAuth.admin(1))).andExpect(jsonPath(owned).isNotEmpty());
        mvc.perform(get("/api/orders").with(TestAuth.admin(2))).andExpect(jsonPath(owned).isEmpty());
    }

    @Test
    void only_the_owner_or_an_admin_can_cancel_an_order() throws Exception {
        long item = createItemWithStock(10);
        long order = orderFrom(TestAuth.customer(1), cartWithItem(TestAuth.customer(1), item));
        assertEquals(8, stock(item));

        mvc.perform(post("/api/orders/" + order + "/cancel").with(TestAuth.otherCustomer(1)))
                .andExpect(status().isNotFound());
        assertEquals(8, stock(item));

        mvc.perform(post("/api/orders/" + order + "/cancel").with(TestAuth.customer(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertEquals(10, stock(item));
    }

    @Test
    void an_admin_can_cancel_any_order_of_the_restaurant() throws Exception {
        long item = createItemWithStock(10);
        long order = orderFrom(TestAuth.customer(1), cartWithItem(TestAuth.customer(1), item));

        mvc.perform(post("/api/orders/" + order + "/cancel").with(TestAuth.admin(1)))
                .andExpect(status().isOk());
        assertEquals(10, stock(item));
    }
}