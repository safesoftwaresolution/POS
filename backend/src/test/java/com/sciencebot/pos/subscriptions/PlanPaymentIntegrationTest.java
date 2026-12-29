package com.sciencebot.pos.subscriptions;

import com.jayway.jsonpath.JsonPath;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Paying a plan request online (checkout, return from Wompi, signed webhook) through the real HTTP layer, security
 * and database. Wompi's API is a local fake server; the tests run without a test transaction so every call commits
 * on its own and the concurrency test can use real threads.
 */
@SpringBootTest(properties = {
        "payments.wompi.enabled=true",
        "payments.wompi.environment=sandbox",
        "payments.wompi.public-key=pub_test_PUBLIC",
        "payments.wompi.private-key=prv_test_PRIVATE",
        "payments.wompi.events-secret=test_events_SECRET",
        "payments.wompi.integrity-secret=test_integrity_SECRET",
        "app.frontend-url=https://app.example.test"})
@AutoConfigureMockMvc
class PlanPaymentIntegrationTest {

    private static final String PLAN = "PAYPLAN";
    private static final String EVENTS_SECRET = "test_events_SECRET";
    private static final String WEBHOOK = "/api/v1/payments/wompi/events";
    /** The monthly price of the test plan (100) in cents. */
    private static final long PRICE_IN_CENTS = 10000L;

    /** Transactions the fake Wompi answers to {@code GET /v1/transactions/{id}}, by id. */
    private static final Map<String, String> FAKE_WOMPI = new ConcurrentHashMap<>();
    private static final HttpServer WOMPI_SERVER = startFakeWompi();

    private static HttpServer startFakeWompi() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/v1/transactions/", exchange -> {
                String id = exchange.getRequestURI().getPath().substring("/v1/transactions/".length());
                String body = FAKE_WOMPI.get(id);
                byte[] bytes = (body == null ? "{}" : body).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(body == null ? 404 : 200, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.setExecutor(Executors.newFixedThreadPool(4));
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @DynamicPropertySource
    static void wompiApi(DynamicPropertyRegistry registry) {
        registry.add("payments.wompi.api-url", () -> "http://localhost:" + WOMPI_SERVER.getAddress().getPort() + "/v1");
    }

    @AfterAll
    static void stopFakeWompi() {
        WOMPI_SERVER.stop(0);
    }

    @Autowired private SubscriptionFacade subscriptionFacade;
    @Autowired private StoreFacade storeFacade;
    @Autowired private JdbcClient jdbc;
    @Autowired private MockMvc mvc;

    private StoreDto store;
    private StoreDto otherStore;
    private Long requestId;

    private static RequestPostProcessor admin() {
        return user("dueno").roles("ADMINISTRATOR");
    }

    @BeforeEach
    void createStoreWithAPendingRequest() {
        jdbc.sql("INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price, yearly_price) "
                + "SELECT 'PAYPLAN', 'Pagable', 4, 97, 100, 1000 WHERE NOT EXISTS (SELECT 1 FROM plans WHERE code = 'PAYPLAN')")
                .update();
        store = newStore();
        otherStore = newStore();
        requestId = pendingRequestOf(store);
    }

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        FAKE_WOMPI.clear();
        for (StoreDto s : List.of(store, otherStore)) {
            jdbc.sql("DELETE FROM payment_attempts WHERE store_id = ?").param(s.id()).update();
            for (String table : List.of("notifications", "plan_requests", "subscription_events", "store_subscriptions")) {
                jdbc.sql("DELETE FROM " + table + " WHERE store_id = ?").param(s.id()).update();
            }
            storeFacade.deleteStore(s.id(), s.name());
        }
        jdbc.sql("DELETE FROM plans WHERE code = ?").param(PLAN).update();
    }

    // ---------------------------------------------------------------- helpers

    private StoreDto newStore() {
        StoreDto created = storeFacade.createStore(new CreateStoreCommand("Tienda plan pago " + System.nanoTime(), null,
                null, "planpay" + System.nanoTime() + "@subscriptions.test", null, null, null));
        storeFacade.changeStatus(created.id(), "ACTIVE");
        return created;
    }

    private Long pendingRequestOf(StoreDto owner) {
        TenantContext.setStoreId(owner.id());
        try {
            return subscriptionFacade.requestPlan(new CreatePlanRequestCommand(PLAN, BillingCycle.MONTHLY)).id();
        } finally {
            TenantContext.clear();
        }
    }

    private long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    private String text(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query((rs, n) -> rs.getString(1)).single();
    }

    private ResultActions checkout(StoreDto as, Long id) throws Exception {
        TenantContext.setStoreId(as.id());
        try {
            return mvc.perform(post("/api/v1/subscriptions/me/requests/" + id + "/checkout").with(admin()));
        } finally {
            TenantContext.clear();
        }
    }

    private String startCheckout() throws Exception {
        String json = checkout(store, requestId).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(json, "$.reference");
    }

    private ResultActions sync(StoreDto as, String body) throws Exception {
        TenantContext.setStoreId(as.id());
        try {
            return mvc.perform(post("/api/v1/subscriptions/me/payments/sync").with(admin())
                    .contentType(MediaType.APPLICATION_JSON).content(body));
        } finally {
            TenantContext.clear();
        }
    }

    private static String syncBody(String transactionId) {
        return "{\"transactionId\":\"" + transactionId + "\"}";
    }

    private static void wompiAnswers(String transactionId, String reference, String status, long cents) {
        FAKE_WOMPI.put(transactionId, """
                {"data":{"id":"%s","reference":"%s","status":"%s","amount_in_cents":%d,"currency":"COP",
                 "payment_method_type":"CARD","status_message":null}}
                """.formatted(transactionId, reference, status, cents));
    }

    private static String eventJson(String reference, String txId, String status, long cents) {
        long timestamp = 1530291411L;
        String checksum = sha256Hex(txId + status + cents + timestamp + EVENTS_SECRET);
        return """
                {"event":"transaction.updated","data":{"transaction":{"id":"%s","amount_in_cents":%d,"reference":"%s",
                 "currency":"COP","payment_method_type":"CARD","status":"%s","status_message":null}},
                 "environment":"test",
                 "signature":{"properties":["transaction.id","transaction.status","transaction.amount_in_cents"],
                              "checksum":"%s"},
                 "timestamp":%d,"sent_at":"2018-07-20T16:45:05.000Z"}
                """.formatted(txId, cents, reference, status, checksum, timestamp);
    }

    private ResultActions webhook(String reference, String txId, String status, long cents) throws Exception {
        return mvc.perform(post(WEBHOOK).contentType(MediaType.APPLICATION_JSON)
                .content(eventJson(reference, txId, status, cents)));
    }

    private LocalDateTime periodEnd() {
        return subscriptionFacade.findForStore(store.id()).orElseThrow().currentPeriodEnd();
    }

    // ---------------------------------------------------------------- one-step online payment (RN-SUB-019)

    private ResultActions payOnline(StoreDto as, String plan) throws Exception {
        TenantContext.setStoreId(as.id());
        try {
            return mvc.perform(post("/api/v1/subscriptions/me/checkout").with(admin())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"planCode\":\"" + plan + "\",\"billingCycle\":\"MONTHLY\"}"));
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void payOnline_createsTheRequestAndItsCheckoutInOneCall_andTheApprovedPaymentActivatesThePlan() throws Exception {
        String json = payOnline(otherStore, PLAN).andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountInCents").value(PRICE_IN_CENTS))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String reference = JsonPath.read(json, "$.reference");
        assertEquals("ONLINE", text("SELECT payment_channel FROM plan_requests WHERE store_id = ? AND status = 'PENDING'",
                otherStore.id()));

        webhook(reference, "TX-ONE-STEP", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());

        assertEquals("APPROVED", text("SELECT status FROM plan_requests WHERE store_id = ?", otherStore.id()));
    }

    @Test
    void payOnline_withAPendingRequest_is409AndCreatesNoPayment() throws Exception {
        payOnline(store, PLAN).andExpect(status().isConflict());

        assertEquals(1L, count("SELECT COUNT(*) FROM plan_requests WHERE store_id = ?", store.id()));
        assertEquals(0L, count("SELECT COUNT(*) FROM payment_attempts WHERE store_id = ?", store.id()));
    }

    @Test
    void aRequestSentToSupport_keepsItsChannel_evenIfItsCheckoutIsOpened() throws Exception {
        startCheckout();

        assertEquals("SUPPORT", text("SELECT payment_channel FROM plan_requests WHERE id = ?", requestId));
        TenantContext.setStoreId(store.id());
        try {
            mvc.perform(get("/api/v1/subscriptions/me").with(admin()))
                    .andExpect(jsonPath("$.pendingRequest.paymentChannel").value("SUPPORT"));
        } finally {
            TenantContext.clear();
        }
    }

    // ---------------------------------------------------------------- checkout (S5)

    @Test
    void checkout_ofTheOwnPendingRequest_is201WithTheSignedUrl() throws Exception {
        checkout(store, requestId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value(org.hamcrest.Matchers.startsWith("PLAN-" + requestId + "-")))
                .andExpect(jsonPath("$.amountInCents").value(PRICE_IN_CENTS))
                .andExpect(jsonPath("$.currency").value("COP"))
                .andExpect(jsonPath("$.checkoutUrl").value(org.hamcrest.Matchers.startsWith("https://checkout.wompi.co/p/?")))
                .andExpect(jsonPath("$.checkoutUrl").value(org.hamcrest.Matchers.containsString("amount-in-cents=10000")))
                .andExpect(jsonPath("$.checkoutUrl").value(
                        org.hamcrest.Matchers.containsString("redirect-url=https%3A%2F%2Fapp.example.test%2Fplan")));

        assertEquals(1L, count("SELECT COUNT(*) FROM payment_attempts WHERE store_id = ? AND purpose = 'PLAN_REQUEST' "
                + "AND purpose_id = ? AND status = 'PENDING' AND created_by = 'dueno'", store.id(), requestId));
    }

    @Test
    void checkout_ofARequestOfAnotherStore_orAnUnknownOne_is404() throws Exception {
        checkout(otherStore, requestId).andExpect(status().isNotFound());
        checkout(store, 999_999_999L).andExpect(status().isNotFound());

        assertEquals(0L, count("SELECT COUNT(*) FROM payment_attempts WHERE store_id IN (?, ?)", store.id(), otherStore.id()));
    }

    @Test
    void checkout_ofARequestThatIsNoLongerPending_is409() throws Exception {
        TenantContext.setStoreId(store.id());
        try {
            subscriptionFacade.cancelRequest(requestId);
        } finally {
            TenantContext.clear();
        }

        checkout(store, requestId).andExpect(status().isConflict());

        assertEquals(0L, count("SELECT COUNT(*) FROM payment_attempts WHERE store_id = ?", store.id()));
    }

    @Test
    void checkout_withAPaymentAlreadyInProcess_is409() throws Exception {
        String reference = startCheckout();
        wompiAnswers("TX-PSE", reference, "PENDING", PRICE_IN_CENTS);
        sync(store, syncBody("TX-PSE")).andExpect(status().isOk());

        checkout(store, requestId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Ya hay un pago en proceso para esta solicitud"));
    }

    @Test
    void checkout_requiresTheAdministratorRole() throws Exception {
        TenantContext.setStoreId(store.id());
        try {
            mvc.perform(post("/api/v1/subscriptions/me/requests/" + requestId + "/checkout")
                    .with(user("cajero").roles("SELLER"))).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/subscriptions/me/payments/sync").with(user("cajero").roles("SELLER"))
                    .contentType(MediaType.APPLICATION_JSON).content(syncBody("TX-1"))).andExpect(status().isForbidden());
        } finally {
            TenantContext.clear();
        }
    }

    // ---------------------------------------------------------------- sync (S8)

    @Test
    void sync_afterAnApprovedTransaction_is200AndTheRequestIsApprovedByWompi() throws Exception {
        String reference = startCheckout();
        wompiAnswers("TX-S1", reference, "APPROVED", PRICE_IN_CENTS);
        LocalDateTime before = periodEnd();

        sync(store, syncBody("TX-S1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value(reference))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.planRequestStatus").value("APPROVED"))
                .andExpect(jsonPath("$.paymentApplied").value(true));

        assertEquals("wompi", text("SELECT reviewed_by FROM plan_requests WHERE id = ?", requestId));
        assertEquals("TX-S1", text("SELECT payment_reference FROM plan_requests WHERE id = ?", requestId));
        assertEquals(before.plusMonths(1), periodEnd());
    }

    @Test
    void sync_whileThePaymentIsStillPending_leavesTheRequestPending() throws Exception {
        String reference = startCheckout();
        wompiAnswers("TX-S2", reference, "PENDING", PRICE_IN_CENTS);

        sync(store, syncBody("TX-S2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.planRequestStatus").value("PENDING"))
                .andExpect(jsonPath("$.paymentApplied").value(false));
    }

    /** Two checkouts of one request, both paid: the plan is active, but the second payment bought nothing. */
    @Test
    void sync_aSecondPaymentOfAnAlreadyPaidRequest_isReportedAsNotApplied() throws Exception {
        String first = startCheckout();
        String second = startCheckout();
        wompiAnswers("TX-D1", first, "APPROVED", PRICE_IN_CENTS);
        wompiAnswers("TX-D2", second, "APPROVED", PRICE_IN_CENTS);
        sync(store, syncBody("TX-D1")).andExpect(jsonPath("$.paymentApplied").value(true));

        sync(store, syncBody("TX-D2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.planRequestStatus").value("APPROVED"))
                .andExpect(jsonPath("$.paymentApplied").value(false));

        assertUnapplied(second, "TX-D2");
        sync(store, syncBody("TX-D1")).andExpect(jsonPath("$.paymentApplied").value(true));
    }

    @Test
    void sync_anApprovedPaymentOfACanceledRequest_isReportedAsNotApplied() throws Exception {
        String reference = startCheckout();
        TenantContext.setStoreId(store.id());
        try {
            subscriptionFacade.cancelRequest(requestId);
        } finally {
            TenantContext.clear();
        }
        wompiAnswers("TX-C1", reference, "APPROVED", PRICE_IN_CENTS);

        sync(store, syncBody("TX-C1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.planRequestStatus").value("CANCELED"))
                .andExpect(jsonPath("$.paymentApplied").value(false));
    }

    @Test
    void sync_aDeclinedPayment_reportsItAndLeavesTheRequestPending() throws Exception {
        String reference = startCheckout();
        wompiAnswers("TX-S3", reference, "DECLINED", PRICE_IN_CENTS);

        sync(store, syncBody("TX-S3")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.planRequestStatus").value("PENDING"));
        assertEquals(0L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()));
    }

    @Test
    void sync_aTransactionOfAnotherStore_is404_andChangesNothing() throws Exception {
        String reference = startCheckout();
        wompiAnswers("TX-S4", reference, "APPROVED", PRICE_IN_CENTS);

        sync(otherStore, syncBody("TX-S4")).andExpect(status().isNotFound());

        assertEquals("PENDING", text("SELECT status FROM plan_requests WHERE id = ?", requestId));
        assertEquals("PENDING", text("SELECT status FROM payment_attempts WHERE reference = ?", reference));
    }

    @Test
    void sync_withAnInvalidTransactionId_is400() throws Exception {
        sync(store, "{}").andExpect(status().isBadRequest());
        sync(store, "{\"transactionId\":\"\"}").andExpect(status().isBadRequest());
        sync(store, syncBody("../x")).andExpect(status().isBadRequest());
    }

    @Test
    void sync_whenWompiDoesNotKnowTheTransaction_is502() throws Exception {
        sync(store, syncBody("TX-NOPE")).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("No se pudo consultar el pago en Wompi"));
    }

    // ---------------------------------------------------------------- approval by payment (S10)

    @Test
    void aSignedApprovedWebhook_approvesTheRequestWithTheActorWompi() throws Exception {
        String reference = startCheckout();
        LocalDateTime before = periodEnd();

        webhook(reference, "TX-W1", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());

        assertEquals("APPROVED", text("SELECT status FROM plan_requests WHERE id = ?", requestId));
        assertEquals("wompi", text("SELECT reviewed_by FROM plan_requests WHERE id = ?", requestId));
        assertEquals("TX-W1", text("SELECT payment_reference FROM plan_requests WHERE id = ?", requestId));
        assertEquals("wompi", text("SELECT performed_by FROM subscription_events WHERE store_id = ? "
                + "AND event_type = 'REQUEST_APPROVED'", store.id()));
        assertEquals("wompi", text("SELECT performed_by FROM store_status_audit WHERE store_id = ? "
                + "AND new_status = 'PLAN_CHANGED'", store.id()));
        assertEquals(PLAN, text("SELECT plan_code FROM stores WHERE id = ?", store.id()));
        StoreSubscriptionDto subscription = subscriptionFacade.findForStore(store.id()).orElseThrow();
        assertEquals(SubscriptionKind.PAID, subscription.kind());
        assertEquals(before.plusMonths(1), subscription.currentPeriodEnd());
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ? AND type = 'PLAN_REQUEST_APPROVED'",
                store.id()));
        assertEquals(0L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'PAYMENT_UNAPPLIED'",
                store.id()));
    }

    @Test
    void anApprovedRetryAfterADeclinedWebhook_approvesTheRequestAndOpensOnePeriod() throws Exception {
        String reference = startCheckout();
        LocalDateTime before = periodEnd();

        webhook(reference, "TX-RT1", "DECLINED", PRICE_IN_CENTS).andExpect(status().isOk());
        assertEquals("PENDING", text("SELECT status FROM plan_requests WHERE id = ?", requestId));
        webhook(reference, "TX-RT2", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());

        assertEquals("APPROVED", text("SELECT status FROM plan_requests WHERE id = ?", requestId));
        assertEquals("TX-RT2", text("SELECT payment_reference FROM plan_requests WHERE id = ?", requestId));
        assertEquals(before.plusMonths(1), periodEnd());
    }

    @Test
    void theSameApprovedWebhookTwice_opensOnePeriod() throws Exception {
        String reference = startCheckout();
        LocalDateTime before = periodEnd();

        webhook(reference, "TX-W2", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());
        webhook(reference, "TX-W2", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());

        assertEquals(before.plusMonths(1), periodEnd());
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()));
    }

    @Test
    void aPaymentForARequestApprovedByHand_isUnapplied_andNoSecondPeriodOpens() throws Exception {
        String reference = startCheckout();
        authenticateAs("root");
        subscriptionFacade.approveRequest(requestId, new ApprovePlanRequestCommand("MANUAL-1"));
        SecurityContextHolder.clearContext();
        LocalDateTime afterManual = periodEnd();

        webhook(reference, "TX-W3", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());

        assertEquals(afterManual, periodEnd(), "no second period");
        assertEquals("MANUAL-1", text("SELECT payment_reference FROM plan_requests WHERE id = ?", requestId));
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()));
        assertUnapplied(reference, "TX-W3");
        assertEquals("APPROVED", text("SELECT status FROM payment_attempts WHERE reference = ?", reference),
                "the payment itself stays recorded as approved");
    }

    @Test
    void aPaymentForACanceledRequest_isUnapplied() throws Exception {
        String reference = startCheckout();
        TenantContext.setStoreId(store.id());
        try {
            subscriptionFacade.cancelRequest(requestId);
        } finally {
            TenantContext.clear();
        }
        LocalDateTime before = periodEnd();

        webhook(reference, "TX-W4", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());

        assertEquals(before, periodEnd());
        assertEquals("CANCELED", text("SELECT status FROM plan_requests WHERE id = ?", requestId));
        assertUnapplied(reference, "TX-W4");
    }

    @Test
    void anAttemptWhoseAmountDiffersFromTheRequest_isUnapplied_andTheRequestStaysPending() throws Exception {
        // Defence in depth: payments already compares Wompi with the attempt; here the attempt itself disagrees with
        // the request (e.g. a price edited after the checkout), so subscriptions must refuse to approve.
        String reference = "PLAN-" + requestId + "-MISMATCH0001";
        LocalDateTime now = LocalDateTime.now();
        jdbc.sql("INSERT INTO payment_attempts (reference, purpose, purpose_id, store_id, amount_in_cents, currency, "
                        + "environment, status, created_by, created_at, updated_at) "
                        + "VALUES (?, 'PLAN_REQUEST', ?, ?, 5000, 'COP', 'SANDBOX', 'PENDING', 'dueno', ?, ?)")
                .params(reference, requestId, store.id(), Timestamp.valueOf(now), Timestamp.valueOf(now)).update();
        LocalDateTime before = periodEnd();

        webhook(reference, "TX-W5", "APPROVED", 5000).andExpect(status().isOk());

        assertEquals(before, periodEnd());
        assertEquals("PENDING", text("SELECT status FROM plan_requests WHERE id = ?", requestId));
        assertUnapplied(reference, "TX-W5");
    }

    @Test
    void aPaymentForARequestOfAnotherStore_isUnapplied_andNothingChangesThere() throws Exception {
        Long otherRequest = pendingRequestOf(otherStore);
        String reference = "PLAN-" + otherRequest + "-CROSSSTORE001";
        LocalDateTime now = LocalDateTime.now();
        // an attempt of `store` that points at the request of `otherStore`
        jdbc.sql("INSERT INTO payment_attempts (reference, purpose, purpose_id, store_id, amount_in_cents, currency, "
                        + "environment, status, created_by, created_at, updated_at) "
                        + "VALUES (?, 'PLAN_REQUEST', ?, ?, ?, 'COP', 'SANDBOX', 'PENDING', 'dueno', ?, ?)")
                .params(reference, otherRequest, store.id(), PRICE_IN_CENTS, Timestamp.valueOf(now), Timestamp.valueOf(now))
                .update();

        webhook(reference, "TX-W6", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());

        assertEquals("PENDING", text("SELECT status FROM plan_requests WHERE id = ?", otherRequest));
        assertEquals(0L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                otherStore.id()));
        assertUnapplied(reference, "TX-W6");
    }

    @Test
    void theSameApprovedTransactionAppliedAtTheSameTimeByWebhookAndSync_opensOnePeriod() throws Exception {
        String reference = startCheckout();
        wompiAnswers("TX-C1", reference, "APPROVED", PRICE_IN_CENTS);
        LocalDateTime before = periodEnd();

        List<Callable<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            tasks.add(() -> {
                webhook(reference, "TX-C1", "APPROVED", PRICE_IN_CENTS).andExpect(status().isOk());
                return null;
            });
            tasks.add(() -> {
                sync(store, syncBody("TX-C1")).andExpect(status().isOk())
                        .andExpect(jsonPath("$.planRequestStatus").value("APPROVED"));
                return null;
            });
        }
        runTogether(tasks);

        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()), "exactly one approval event");
        assertEquals(0L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'PAYMENT_UNAPPLIED'",
                store.id()));
        assertEquals(before.plusMonths(1), periodEnd(), "exactly one period");
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ? AND type = 'PLAN_REQUEST_APPROVED'",
                store.id()));
        assertEquals("APPROVED", text("SELECT status FROM payment_attempts WHERE reference = ?", reference));
    }

    // ---------------------------------------------------------------- what stays as it was

    @Test
    void manualApproval_stillRecordsTheAuthenticatedSuperAdminAsTheActor() {
        authenticateAs("root");

        subscriptionFacade.approveRequest(requestId, new ApprovePlanRequestCommand("MANUAL-2"));

        assertEquals("root", text("SELECT reviewed_by FROM plan_requests WHERE id = ?", requestId));
        assertEquals("root", text("SELECT performed_by FROM subscription_events WHERE store_id = ? "
                + "AND event_type = 'REQUEST_APPROVED'", store.id()));
        assertEquals("root", text("SELECT performed_by FROM store_status_audit WHERE store_id = ? "
                + "AND new_status = 'PLAN_CHANGED'", store.id()));
    }

    @Test
    void getMine_stillWorks_andAnnouncesThatOnlinePaymentIsAvailable() throws Exception {
        TenantContext.setStoreId(store.id());
        try {
            mvc.perform(get("/api/v1/subscriptions/me").with(admin()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.storeId").value(store.id()))
                    .andExpect(jsonPath("$.pendingRequest.id").value(requestId))
                    .andExpect(jsonPath("$.onlinePaymentAvailable").value(true));
        } finally {
            TenantContext.clear();
        }
    }

    // ---------------------------------------------------------------- support

    private static String sha256Hex(String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void authenticateAs(String username) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(username, "x",
                List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))));
    }

    private void assertUnapplied(String reference, String transactionId) {
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'PAYMENT_UNAPPLIED'",
                store.id()));
        String detail = text("SELECT detail FROM subscription_events WHERE store_id = ? AND event_type = 'PAYMENT_UNAPPLIED'",
                store.id());
        assertTrue(detail.contains(reference), detail);
        assertTrue(detail.contains(transactionId), detail);
        assertEquals("wompi", text("SELECT performed_by FROM subscription_events WHERE store_id = ? "
                + "AND event_type = 'PAYMENT_UNAPPLIED'", store.id()));
    }

    private void runTogether(List<Callable<Void>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Void>> futures = new ArrayList<>();
        for (Callable<Void> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    return task.call();
                } finally {
                    TenantContext.clear();
                }
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        for (Future<Void> future : futures) {
            future.get(60, TimeUnit.SECONDS);
        }
        pool.shutdown();
    }
}
