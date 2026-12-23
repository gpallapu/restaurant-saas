package com.restaurantsaas.restaurant_saas.order;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class OrderCheckoutTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired ReservationExpiryJob expiryJob;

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

    private long createItem(String name, String price, int stock) throws Exception {
        MvcResult r = mvc.perform(post("/api/menu").with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"x\",\"price\":" + price + "}"))
                .andExpect(status().isCreated()).andReturn();
        long id = idFrom(r, "$.id");
        itemIds.add(id);
        mvc.perform(put("/api/inventory/" + id).with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":" + stock + "}"))
                .andExpect(status().isOk());
        return id;
    }

    private long cartWith(long[]... lines) throws Exception {
        MvcResult r = mvc.perform(post("/api/carts").with(TestAuth.tenant(1)))
                .andExpect(status().isCreated()).andReturn();
        long cartId = idFrom(r, "$.cartId");
        cartIds.add(cartId);
        for (long[] line : lines) {
            mvc.perform(put("/api/carts/" + cartId + "/items/" + line[0]).with(TestAuth.tenant(1))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"quantity\":" + line[1] + "}"))
                    .andExpect(status().isOk());
        }
        return cartId;
    }

    private long checkoutOk(long cartId) throws Exception {
        MvcResult r = mvc.perform(post("/api/carts/" + cartId + "/checkout").with(TestAuth.tenant(1)))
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
    void checkout_reduces_stock_and_copies_prices() throws Exception {
        long a = createItem("TEST-A", "10.00", 10);
        long cart = cartWith(new long[]{a, 3});

        MvcResult r = mvc.perform(post("/api/carts/" + cart + "/checkout").with(TestAuth.tenant(1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.total").value(30.0))
                .andExpect(jsonPath("$.lines[0].unitPrice").value(10.0))
                .andReturn();
        orderIds.add(idFrom(r, "$.orderId"));

        assertEquals(7, stock(a));
    }

    @Test
    void not_enough_stock_rolls_back_the_whole_order() throws Exception {
        long a = createItem("TEST-A", "10.00", 10);
        long b = createItem("TEST-B", "5.00", 1);
        long cart = cartWith(new long[]{a, 2}, new long[]{b, 5});

        mvc.perform(post("/api/carts/" + cart + "/checkout").with(TestAuth.tenant(1)))
                .andExpect(status().isConflict());

        // A was reserved before B failed; the rollback must have restored it
        assertEquals(10, stock(a));
        assertEquals(1, stock(b));
        int orderLines = jdbc.sql("SELECT count(*) FROM order_items WHERE menu_item_id IN (:a, :b)")
                .param("a", a).param("b", b).query(Integer.class).single();
        assertEquals(0, orderLines);
    }

    @Test
    void cancelling_twice_returns_stock_only_once() throws Exception {
        long a = createItem("TEST-A", "10.00", 10);
        long order = checkoutOk(cartWith(new long[]{a, 4}));
        assertEquals(6, stock(a));

        mvc.perform(post("/api/orders/" + order + "/cancel").with(TestAuth.tenant(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertEquals(10, stock(a));

        mvc.perform(post("/api/orders/" + order + "/cancel").with(TestAuth.tenant(1)))
                .andExpect(status().isConflict());
        assertEquals(10, stock(a));
    }

    @Test
    void other_tenant_cannot_see_or_cancel_the_order() throws Exception {
        long a = createItem("TEST-A", "10.00", 10);
        long order = checkoutOk(cartWith(new long[]{a, 2}));

        mvc.perform(get("/api/orders/" + order).with(TestAuth.tenant(2)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/orders/" + order + "/cancel").with(TestAuth.tenant(2)))
                .andExpect(status().isNotFound());
        assertEquals(8, stock(a));
    }

    @Test
    void expired_reservation_is_released_by_the_job() throws Exception {
         long a = createItem("TEST-A", "10.00", 10);
        long order = checkoutOk(cartWith(new long[]{a, 3}));
        assertEquals(7, stock(a));

        jdbc.sql("UPDATE reservations SET expires_at = now() - interval '1 minute' WHERE order_id = :id")
                .param("id", order).update();
        expiryJob.releaseExpired();

        assertEquals(10, stock(a));
        mvc.perform(get("/api/orders/" + order).with(TestAuth.tenant(1)))
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }
}