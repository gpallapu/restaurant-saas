package com.restaurantsaas.restaurant_saas.inventory;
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
// plus the AutoConfigureMockMvc import that worked in TenantIsolationTest

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class InventoryConcurrencyTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.sql("""
                DELETE FROM inventory WHERE menu_item_id IN
                (SELECT id FROM menu_items WHERE name LIKE 'TEST-%')
                """).update();
        jdbc.sql("DELETE FROM menu_items WHERE name LIKE 'TEST-%'").update();
    }

    @Test
    void parallel_reservations_never_oversell() throws Exception {
        // 1. create a test dish for tenant 1
        MvcResult created = mvc.perform(post("/api/menu")
                        .with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Last Portions\",\"description\":\"x\",\"price\":10.00}"))
                .andExpect(status().isCreated())
                .andReturn();
        long itemId = ((Number) JsonPath.read(
                created.getResponse().getContentAsString(), "$.id")).longValue();

        // 2. stock of exactly 5
        mvc.perform(put("/api/inventory/" + itemId)
                        .with(TestAuth.tenant(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":5}"))
                .andExpect(status().isOk());

        // 3. 20 customers try to reserve 1 portion each, at the same time
        int attempts = 20;
        ExecutorService pool = Executors.newFixedThreadPool(10);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            futures.add(pool.submit(() -> mvc.perform(
                            post("/api/inventory/" + itemId + "/reserve")
                                    .with(TestAuth.tenant(1))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"quantity\":1}"))
                    .andReturn().getResponse().getStatus()));
        }

        int succeeded = 0;
        int rejected = 0;
        for (Future<Integer> f : futures) {
            int code = f.get();
            if (code == 200) succeeded++;
            else if (code == 409) rejected++;
        }
        pool.shutdown();

        // 4. exactly 5 win, 15 are refused, and stock ends at exactly 0
        assertEquals(5, succeeded, "Exactly the available stock may be reserved");
        assertEquals(15, rejected);
        Integer remaining = jdbc.sql(
                        "SELECT quantity FROM inventory WHERE menu_item_id = :id")
                .param("id", itemId).query(Integer.class).single();
        assertEquals(0, remaining);
    }
}