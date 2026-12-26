package com.restaurantsaas.restaurant_saas.payment;

import com.jayway.jsonpath.JsonPath;
import com.restaurantsaas.restaurant_saas.TestAuth;
import com.restaurantsaas.restaurant_saas.order.ReservationExpiryJob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
// plus the AutoConfigureMockMvc import that works in TenantIsolationTest

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired FakeGateway fake;
    @Autowired ReservationExpiryJob expiryJob;

    @Autowired PaymentReconciliationJob reconciliationJob;

    private final List<Long> itemIds = new ArrayList<>();
    private final List<Long> cartIds = new ArrayList<>();
    private final List<Long> orderIds = new ArrayList<>();
    private long itemId;

    @AfterEach
    void cleanUp() {
        for (Long id : orderIds) jdbc.sql("DELETE FROM orders WHERE id = :id").param("id", id).update();
        for (Long id : cartIds) jdbc.sql("DELETE FROM carts WHERE id = :id").param("id", id).update();
        for (Long id : itemIds) {
            jdbc.sql("DELETE FROM inventory WHERE menu_item_id = :id").param("id", id).update();
            jdbc.sql("DELETE FROM menu_items WHERE id = :id").param("id", id).update();
        }
    }

    private RequestPostProcessor owner() { return TestAuth.customer(1); }

    private long idFrom(MvcResult r, String path) throws Exception {
        return ((Number) JsonPath.read(r.getResponse().getContentAsString(), path)).longValue();
    }

    // A PENDING order of 2 x 10.00 (total 20.00) for the customer, from stock of 10
    private long newOrder() throws Exception {
        MvcResult item = mvc.perform(post("/api/menu").with(TestAuth.admin(1))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TEST-Pay\",\"description\":\"x\",\"price\":10.00}"))
                .andExpect(status().isCreated()).andReturn();
        itemId = idFrom(item, "$.id");
        itemIds.add(itemId);
        mvc.perform(put("/api/inventory/" + itemId).with(TestAuth.admin(1))
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":10}")).andExpect(status().isOk());

        MvcResult cart = mvc.perform(post("/api/carts").with(owner())).andExpect(status().isCreated()).andReturn();
        long cartId = idFrom(cart, "$.cartId");
        cartIds.add(cartId);
        mvc.perform(put("/api/carts/" + cartId + "/items/" + itemId).with(owner())
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":2}")).andExpect(status().isOk());

        MvcResult order = mvc.perform(post("/api/carts/" + cartId + "/checkout").with(owner()))
                .andExpect(status().isCreated()).andReturn();
        long orderId = idFrom(order, "$.orderId");
        orderIds.add(orderId);
        return orderId;
    }

    private MvcResult start(long orderId, RequestPostProcessor user, int expected) throws Exception {
        return mvc.perform(post("/api/orders/" + orderId + "/payments").with(user))
                .andExpect(status().is(expected)).andReturn();
    }

    private ResultActions confirm(long paymentId, String providerPaymentId, String signature,
                                  RequestPostProcessor user) throws Exception {
        return mvc.perform(post("/api/payments/" + paymentId + "/confirm").with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"providerPaymentId\":\"" + providerPaymentId + "\",\"signature\":\"" + signature + "\"}"));
    }

    private String providerOrderOf(MvcResult started) throws Exception {
        return JsonPath.read(started.getResponse().getContentAsString(), "$.providerOrderId");
    }

    private String orderStatus(long orderId) {
        return jdbc.sql("SELECT status FROM orders WHERE id = :id").param("id", orderId)
                .query(String.class).single();
    }

    private String reservationStatus(long orderId) {
        return jdbc.sql("SELECT status FROM reservations WHERE order_id = :id LIMIT 1").param("id", orderId)
                .query(String.class).single();
    }

    private int stock() {
        return jdbc.sql("SELECT quantity FROM inventory WHERE menu_item_id = :id AND tenant_id = 1")
                .param("id", itemId).query(Integer.class).single();
    }

    private int minutesLeftOnHold(long orderId) {
        return jdbc.sql("SELECT (extract(epoch FROM (expires_at - now())))::int / 60 FROM reservations WHERE order_id = :id")
                .param("id", orderId).query(Integer.class).single();
    }

    @Test
    void successful_payment_makes_the_order_paid_and_confirms_the_reservation() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        long paymentId = idFrom(started, "$.paymentId");
        assertEquals(2000, idFrom(started, "$.amountMinor"));

        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        confirm(paymentId, providerPayment, FakeGateway.sign(providerOrder, providerPayment), owner())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CAPTURED"))
                .andExpect(jsonPath("$.settledVia").value("BROWSER"));

        assertEquals("PAID", orderStatus(order));
        assertEquals("CONFIRMED", reservationStatus(order));
        assertEquals(8, stock());
        assertEquals("BROWSER", settledVia(order));
    }

    @Test
    void confirming_twice_changes_nothing() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        long paymentId = idFrom(started, "$.paymentId");
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        String signature = FakeGateway.sign(providerOrder, providerPayment);

        confirm(paymentId, providerPayment, signature, owner()).andExpect(jsonPath("$.status").value("CAPTURED"));
        confirm(paymentId, providerPayment, signature, owner())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CAPTURED"));

        assertEquals("PAID", orderStatus(order));
        int rows = jdbc.sql("SELECT count(*) FROM payments WHERE order_id = :id").param("id", order)
                .query(Integer.class).single();
        assertEquals(1, rows);
    }

    @Test
    void a_wrong_signature_is_rejected_and_nothing_changes() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);

        confirm(idFrom(started, "$.paymentId"), providerPayment, "forged-signature", owner())
                .andExpect(status().isBadRequest());

        assertEquals("PENDING", orderStatus(order));
        assertEquals("RESERVED", reservationStatus(order));
    }

    @Test
    void another_customer_cannot_start_or_confirm_a_payment_for_my_order() throws Exception {
        long order = newOrder();
        start(order, TestAuth.otherCustomer(1), 404);

        MvcResult started = start(order, owner(), 201);
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        confirm(idFrom(started, "$.paymentId"), providerPayment,
                FakeGateway.sign(providerOrder, providerPayment), TestAuth.otherCustomer(1))
                .andExpect(status().isNotFound());
        assertEquals("PENDING", orderStatus(order));
    }

    @Test
    void a_payment_of_the_wrong_amount_is_flagged_and_the_order_stays_pending() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder, 1);      // 1 paise instead of 2000

        confirm(idFrom(started, "$.paymentId"), providerPayment,
                FakeGateway.sign(providerOrder, providerPayment), owner())
                .andExpect(jsonPath("$.status").value("AMOUNT_MISMATCH"));
        assertEquals("PENDING", orderStatus(order));
    }

    @Test
    void a_failed_payment_leaves_the_order_pending_and_the_customer_can_retry() throws Exception {
        long order = newOrder();
        MvcResult first = start(order, owner(), 201);
        String firstOrder = providerOrderOf(first);
        String failedPayment = fake.simulateFailure(firstOrder);
        confirm(idFrom(first, "$.paymentId"), failedPayment, FakeGateway.sign(firstOrder, failedPayment), owner())
                .andExpect(jsonPath("$.status").value("FAILED"));
        assertEquals("PENDING", orderStatus(order));

        MvcResult second = start(order, owner(), 201);
        String secondOrder = providerOrderOf(second);
        String goodPayment = fake.simulateCapture(secondOrder);
        confirm(idFrom(second, "$.paymentId"), goodPayment, FakeGateway.sign(secondOrder, goodPayment), owner())
                .andExpect(jsonPath("$.status").value("CAPTURED"));
        assertEquals("PAID", orderStatus(order));
    }

    @Test
    void starting_a_payment_extends_the_hold_only_once() throws Exception {
        long order = newOrder();
        jdbc.sql("UPDATE reservations SET expires_at = now() + interval '1 minute' WHERE order_id = :id")
                .param("id", order).update();
        start(order, owner(), 201);
        assertTrue(minutesLeftOnHold(order) >= 8, "first attempt should extend the hold");

        jdbc.sql("UPDATE reservations SET expires_at = now() + interval '1 minute' WHERE order_id = :id")
                .param("id", order).update();
        start(order, owner(), 201);
        assertTrue(minutesLeftOnHold(order) < 5, "later attempts must not extend it again");
    }

    @Test
    void a_paid_order_is_never_cancelled_by_the_expiry_job() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        confirm(idFrom(started, "$.paymentId"), providerPayment,
                FakeGateway.sign(providerOrder, providerPayment), owner()).andExpect(status().isOk());

        jdbc.sql("UPDATE reservations SET expires_at = now() - interval '1 hour' WHERE order_id = :id")
                .param("id", order).update();
        expiryJob.releaseExpired();

        assertEquals("PAID", orderStatus(order));
        assertEquals(8, stock());
    }

    @Test
    void money_for_an_already_cancelled_order_is_flagged_for_refund() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        mvc.perform(post("/api/orders/" + order + "/cancel").with(owner())).andExpect(status().isOk());
        assertEquals(10, stock());

        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        confirm(idFrom(started, "$.paymentId"), providerPayment,
                FakeGateway.sign(providerOrder, providerPayment), owner())
                .andExpect(jsonPath("$.status").value("NEEDS_REFUND"));

        assertEquals("CANCELLED", orderStatus(order));
        assertEquals(10, stock());
    }

    @Test
    void a_paid_order_cannot_be_paid_again() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        confirm(idFrom(started, "$.paymentId"), providerPayment,
                FakeGateway.sign(providerOrder, providerPayment), owner()).andExpect(status().isOk());

        start(order, owner(), 409);
    }

        private long payInFull(long order) throws Exception {
        MvcResult started = start(order, owner(), 201);
        long paymentId = idFrom(started, "$.paymentId");
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        confirm(paymentId, providerPayment, FakeGateway.sign(providerOrder, providerPayment), owner())
                .andExpect(status().isOk());
        return paymentId;
    }

    private ResultActions webhook(String event, String providerOrder, String paymentId, long amount,
                                  String paymentStatus, String eventId, String signatureOverride) throws Exception {
        String body = """
                {"entity":"event","event":"%s","contains":["payment"],"payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%d,"currency":"INR","status":"%s"}}}}
                """.formatted(event, paymentId, providerOrder, amount, paymentStatus).trim();
        String signature = signatureOverride != null ? signatureOverride : FakeGateway.signWebhook(body);
        return mvc.perform(post("/api/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON)
                .header("X-Razorpay-Signature", signature)
                .header("X-Razorpay-Event-Id", eventId)
                .content(body));
    }

    @Test
    void a_captured_webhook_settles_the_order_without_the_browser() throws Exception {
        long order = newOrder();
        String providerOrder = providerOrderOf(start(order, owner(), 201));

        webhook("payment.captured", providerOrder, "fake_pay_" + UUID.randomUUID(), 2000, "captured",
                "evt_" + UUID.randomUUID(), null).andExpect(status().isOk());

        assertEquals("PAID", orderStatus(order));
        assertEquals("CONFIRMED", reservationStatus(order));
        assertEquals("WEBHOOK", settledVia(order));
    }

    @Test
    void a_webhook_with_a_bad_signature_is_rejected() throws Exception {
        long order = newOrder();
        String providerOrder = providerOrderOf(start(order, owner(), 201));

        webhook("payment.captured", providerOrder, "fake_pay_x", 2000, "captured",
                "evt_" + UUID.randomUUID(), "not-the-signature").andExpect(status().isUnauthorized());

        assertEquals("PENDING", orderStatus(order));
    }

    @Test
    void a_repeated_webhook_event_is_processed_once() throws Exception {
        long order = newOrder();
        String providerOrder = providerOrderOf(start(order, owner(), 201));
        String paymentId = "fake_pay_" + UUID.randomUUID();
        String eventId = "evt_" + UUID.randomUUID();

        webhook("payment.captured", providerOrder, paymentId, 2000, "captured", eventId, null).andExpect(status().isOk());
        webhook("payment.captured", providerOrder, paymentId, 2000, "captured", eventId, null).andExpect(status().isOk());

        int events = jdbc.sql("SELECT count(*) FROM payment_events WHERE event_id = :e").param("e", eventId)
                .query(Integer.class).single();
        assertEquals(1, events);
        assertEquals("PAID", orderStatus(order));
    }

    @Test
    void a_webhook_for_an_unknown_order_is_acknowledged_and_ignored() throws Exception {
        webhook("payment.captured", "order_not_ours", "fake_pay_y", 2000, "captured",
                "evt_" + UUID.randomUUID(), null).andExpect(status().isOk());
    }

    @Test
    void webhook_first_then_browser_confirmation_is_harmless() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);

        webhook("payment.captured", providerOrder, providerPayment, 2000, "captured",
                "evt_" + UUID.randomUUID(), null).andExpect(status().isOk());
        confirm(idFrom(started, "$.paymentId"), providerPayment,
                FakeGateway.sign(providerOrder, providerPayment), owner())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CAPTURED"));

        assertEquals("PAID", orderStatus(order));
        assertEquals("WEBHOOK", settledVia(order));
    }

    @Test
    void a_failed_webhook_marks_the_attempt_failed_and_keeps_the_order_pending() throws Exception {
        long order = newOrder();
        String providerOrder = providerOrderOf(start(order, owner(), 201));

        webhook("payment.failed", providerOrder, "fake_pay_" + UUID.randomUUID(), 2000, "failed",
                "evt_" + UUID.randomUUID(), null).andExpect(status().isOk());

        String status = jdbc.sql("SELECT status FROM payments WHERE provider_order_id = :po")
                .param("po", providerOrder).query(String.class).single();
        assertEquals("FAILED", status);
        assertEquals("PENDING", orderStatus(order));
    }

    @Test
    void an_admin_can_refund_a_late_payment_once() throws Exception {
        long order = newOrder();
        MvcResult started = start(order, owner(), 201);
        mvc.perform(post("/api/orders/" + order + "/cancel").with(owner())).andExpect(status().isOk());
        String providerOrder = providerOrderOf(started);
        String providerPayment = fake.simulateCapture(providerOrder);
        long paymentId = idFrom(started, "$.paymentId");
        confirm(paymentId, providerPayment, FakeGateway.sign(providerOrder, providerPayment), owner())
                .andExpect(jsonPath("$.status").value("NEEDS_REFUND"));

        mvc.perform(post("/api/payments/" + paymentId + "/refund").with(owner())).andExpect(status().isForbidden());
        mvc.perform(post("/api/payments/" + paymentId + "/refund").with(TestAuth.admin(1)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));
        mvc.perform(post("/api/payments/" + paymentId + "/refund").with(TestAuth.admin(1)))
                .andExpect(status().isConflict());
    }

    @Test
    void a_normal_paid_payment_cannot_be_refunded_here() throws Exception {
        long paymentId = payInFull(newOrder());
        mvc.perform(post("/api/payments/" + paymentId + "/refund").with(TestAuth.admin(1)))
                .andExpect(status().isConflict());
    }

    @Test
    void a_lost_browser_result_is_repaired_by_the_reconciliation_job() throws Exception {
        long order = newOrder();
        String providerOrder = providerOrderOf(start(order, owner(), 201));
        fake.simulateCapture(providerOrder);                       // paid at the gateway, nobody told us
        jdbc.sql("UPDATE payments SET created_at = now() - interval '5 minutes' WHERE order_id = :id")
                .param("id", order).update();

        reconciliationJob.reconcile();

        assertEquals("PAID", orderStatus(order));
        assertEquals("RECONCILE", settledVia(order));
    }

    @Test
    void a_receipt_exists_only_for_a_paid_order_and_only_for_the_owner_or_an_admin() throws Exception {
        long order = newOrder();
        mvc.perform(get("/api/orders/" + order + "/receipt").with(owner())).andExpect(status().isNotFound());

        payInFull(order);

        MvcResult pdf = mvc.perform(get("/api/orders/" + order + "/receipt").with(owner()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andReturn();
        assertEquals("%PDF", new String(pdf.getResponse().getContentAsByteArray(), 0, 4, StandardCharsets.US_ASCII));

        mvc.perform(get("/api/orders/" + order + "/receipt").with(TestAuth.otherCustomer(1))).andExpect(status().isNotFound());
        mvc.perform(get("/api/orders/" + order + "/receipt").with(TestAuth.admin(1))).andExpect(status().isOk());
        mvc.perform(get("/api/orders/" + order + "/receipt").with(TestAuth.admin(2))).andExpect(status().isNotFound());
    }

    private String settledVia(long orderId) {
        return jdbc.sql("SELECT settled_via FROM payments WHERE order_id = :id AND status = 'CAPTURED'")
                .param("id", orderId).query(String.class).single();
    }
}