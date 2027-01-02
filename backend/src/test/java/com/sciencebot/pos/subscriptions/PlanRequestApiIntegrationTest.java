package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Plan requests, approval and manual period through the real HTTP layer, security and database. */
@SpringBootTest
@Transactional
class PlanRequestApiIntegrationTest {

    private static final String PLAN = "PROTEST";

    @Autowired private StoreFacade storeFacade;
    @Autowired private SubscriptionFacade subscriptionFacade;
    @Autowired private JdbcClient jdbc;
    @Autowired private WebApplicationContext context;
    @Autowired private EntityManager entityManager;

    private MockMvc mockMvc;

    private static RequestPostProcessor admin() {
        return user("dueno").roles("ADMINISTRATOR");
    }

    private static RequestPostProcessor superAdmin() {
        return user("root").roles("SUPER_ADMIN");
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        db().sql("INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price) "
                + "SELECT 'PROTEST', 'Pro test', 4, 99, 100 WHERE NOT EXISTS (SELECT 1 FROM plans WHERE code = 'PROTEST')").update();
        // Monthly price only: the yearly one is "not defined yet".
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private StoreDto activeStore(String tag) {
        StoreDto store = storeFacade.createStore(new CreateStoreCommand("Tienda " + tag, null, null,
                tag + "@planrequests.test", null, null, null));
        storeFacade.changeStatus(store.id(), "ACTIVE");
        return store;
    }

    /** JDBC shares the test transaction with Hibernate but does not trigger its flush: write pending changes first. */
    private JdbcClient db() {
        entityManager.flush();
        entityManager.clear();
        return jdbc;
    }

    private String lastNotifiedState(Long storeId) {
        return db().sql("SELECT last_notified_state FROM store_subscriptions WHERE store_id = ?").param(storeId)
                .query((rs, n) -> rs.getString(1)).list().get(0);
    }

    private long count(String sql, Object... params) {
        return db().sql(sql).params(params).query(Long.class).single();
    }

    private String body(String planCode, String cycle) {
        return "{\"planCode\":" + (planCode == null ? "null" : "\"" + planCode + "\"")
                + ",\"billingCycle\":" + (cycle == null ? "null" : "\"" + cycle + "\"") + "}";
    }

    private Long createRequest(StoreDto store) throws Exception {
        TenantContext.setStoreId(store.id());
        mockMvc.perform(post("/api/v1/subscriptions/me/requests").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content(body(PLAN, "MONTHLY")))
                .andExpect(status().isCreated());
        return db().sql("SELECT id FROM plan_requests WHERE store_id = ? AND status = 'PENDING'").param(store.id())
                .query(Long.class).single();
    }

    // --- back office: consolidated view ---

    @Test
    void backOffice_listsEverySubscriptionWithItsPendingRequest() throws Exception {
        StoreDto withRequest = activeStore("listpending");
        StoreDto plain = activeStore("listplain");
        Long requestId = createRequest(withRequest);

        mockMvc.perform(get("/api/v1/backoffice/subscriptions").with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.storeId == " + withRequest.id() + ")].pendingRequest.id")
                        .value(org.hamcrest.Matchers.contains(requestId.intValue())))
                .andExpect(jsonPath("$[?(@.storeId == " + plain.id() + ")].status")
                        .value(org.hamcrest.Matchers.contains("TRIALING")))
                .andExpect(jsonPath("$[?(@.storeId == " + plain.id() + ")].currentPeriodEnd").isNotEmpty());
    }

    @Test
    void backOffice_subscriptionListIsForbiddenToAStoreAdministrator() throws Exception {
        mockMvc.perform(get("/api/v1/backoffice/subscriptions").with(admin()))
                .andExpect(status().isForbidden());
    }

    // --- store side ---

    @Test
    void create_returns201WithThePriceCopiedAndThePendingRequestInMe() throws Exception {
        StoreDto store = activeStore("create");
        TenantContext.setStoreId(store.id());

        mockMvc.perform(post("/api/v1/subscriptions/me/requests").with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body(PLAN, "MONTHLY")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.storeId").value(store.id()))
                .andExpect(jsonPath("$.storeName").value("Tienda create"))
                .andExpect(jsonPath("$.planCode").value(PLAN))
                .andExpect(jsonPath("$.planName").value("Pro test"))
                .andExpect(jsonPath("$.billingCycle").value("MONTHLY"))
                .andExpect(jsonPath("$.amount").value(100.0))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.requestedBy").value("dueno"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.reviewedBy").doesNotExist());

        mockMvc.perform(get("/api/v1/subscriptions/me").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingRequest.planCode").value(PLAN))
                .andExpect(jsonPath("$.pendingRequest.amount").value(100.0));
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'PLAN_REQUESTED'",
                store.id()));
    }

    @Test
    void create_withoutAPriceForTheCycle_is400WithTheSpanishMessage() throws Exception {
        StoreDto store = activeStore("noprice");
        TenantContext.setStoreId(store.id());

        mockMvc.perform(post("/api/v1/subscriptions/me/requests").with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body(PLAN, "YEARLY")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Este plan aún no tiene precio para ese período"));
        assertEquals(0L, count("SELECT COUNT(*) FROM plan_requests WHERE store_id = ?", store.id()));
    }

    @Test
    void create_withUnknownPlanOrCycleOrMissingFields_is400() throws Exception {
        StoreDto store = activeStore("invalid");
        TenantContext.setStoreId(store.id());

        for (String json : new String[]{body("NOPE", "MONTHLY"), body(PLAN, "WEEKLY"), body(null, "MONTHLY"),
                body(PLAN, null), body("", "MONTHLY")}) {
            mockMvc.perform(post("/api/v1/subscriptions/me/requests").with(admin())
                            .contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void create_aSecondPendingRequest_is409() throws Exception {
        StoreDto store = activeStore("second");
        createRequest(store);

        mockMvc.perform(post("/api/v1/subscriptions/me/requests").with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body(PLAN, "MONTHLY")))
                .andExpect(status().isConflict());
        assertEquals(1L, count("SELECT COUNT(*) FROM plan_requests WHERE store_id = ?", store.id()));
    }

    @Test
    void create_andCancel_areForTheAdministratorOnly() throws Exception {
        StoreDto store = activeStore("roles");
        TenantContext.setStoreId(store.id());

        for (String role : new String[]{"SELLER", "SUPERVISOR"}) {
            mockMvc.perform(post("/api/v1/subscriptions/me/requests").with(user("u").roles(role))
                            .contentType(MediaType.APPLICATION_JSON).content(body(PLAN, "MONTHLY")))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete("/api/v1/subscriptions/me/requests/1").with(user("u").roles(role)))
                    .andExpect(status().isForbidden());
        }
        assertEquals(0L, count("SELECT COUNT(*) FROM plan_requests WHERE store_id = ?", store.id()));
    }

    @Test
    void create_withoutAStoreInContext_is404() throws Exception {
        mockMvc.perform(post("/api/v1/subscriptions/me/requests").with(admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body(PLAN, "MONTHLY")))
                .andExpect(status().isNotFound());
    }

    @Test
    void cancel_returns204_thenTheRequestIsGoneFromMe_andCancelingAgainIs409() throws Exception {
        StoreDto store = activeStore("cancel");
        Long id = createRequest(store);

        mockMvc.perform(delete("/api/v1/subscriptions/me/requests/" + id).with(admin()))
                .andExpect(status().isNoContent());

        assertEquals("CANCELED", db().sql("SELECT status FROM plan_requests WHERE id = ?").param(id).query(String.class).single());
        assertEquals("dueno", db().sql("SELECT reviewed_by FROM plan_requests WHERE id = ?").param(id).query(String.class).single());
        mockMvc.perform(get("/api/v1/subscriptions/me").with(admin()))
                .andExpect(jsonPath("$.pendingRequest").doesNotExist());
        mockMvc.perform(delete("/api/v1/subscriptions/me/requests/" + id).with(admin()))
                .andExpect(status().isConflict());
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_CANCELED'",
                store.id()));
    }

    @Test
    void anotherStoreCannotSeeOrCancelTheRequest() throws Exception {
        StoreDto owner = activeStore("owner");
        StoreDto other = activeStore("other");
        Long id = createRequest(owner);

        TenantContext.setStoreId(other.id());
        mockMvc.perform(delete("/api/v1/subscriptions/me/requests/" + id).with(admin()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/subscriptions/me").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingRequest").doesNotExist());
        assertEquals("PENDING", db().sql("SELECT status FROM plan_requests WHERE id = ?").param(id).query(String.class).single());

        mockMvc.perform(delete("/api/v1/subscriptions/me/requests/999999").with(admin()))
                .andExpect(status().isNotFound());
    }

    // --- back office: list ---

    @Test
    void list_filtersByStatus_allIncludesEverything_invalidIs400_newestFirst() throws Exception {
        StoreDto a = activeStore("lista");
        StoreDto b = activeStore("listb");
        insertRequest(a.id(), "PENDING", LocalDateTime.of(2099, 1, 1, 10, 0));
        insertRequest(b.id(), "REJECTED", LocalDateTime.of(2099, 1, 2, 10, 0));

        mockMvc.perform(get("/api/v1/backoffice/plan-requests?status=PENDING&page=0&size=20").with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].storeId").value(a.id()))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[?(@.status != 'PENDING')]").isEmpty())
                .andExpect(jsonPath("$.totalElements").isNumber())
                .andExpect(jsonPath("$.totalPages").isNumber())
                .andExpect(jsonPath("$.number").value(0))
                .andExpect(jsonPath("$.size").value(20));

        mockMvc.perform(get("/api/v1/backoffice/plan-requests?status=ALL").with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].storeId").value(b.id()))
                .andExpect(jsonPath("$.content[1].storeId").value(a.id()));
        mockMvc.perform(get("/api/v1/backoffice/plan-requests").with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].storeId").value(b.id()));

        mockMvc.perform(get("/api/v1/backoffice/plan-requests?status=NOPE").with(superAdmin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void list_filtersByPaymentChannel_soAnUnfinishedOnlinePaymentIsNotWaitingForApproval() throws Exception {
        StoreDto support = activeStore("chsup");
        StoreDto online = activeStore("chonl");
        insertRequest(support.id(), "PENDING", LocalDateTime.of(2099, 2, 1, 10, 0));
        insertRequest(online.id(), "PENDING", LocalDateTime.of(2099, 2, 2, 10, 0));
        payOnline(online);

        mockMvc.perform(get("/api/v1/backoffice/plan-requests?status=PENDING&channel=SUPPORT").with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].storeId").value(support.id()))
                .andExpect(jsonPath("$.content[?(@.paymentChannel != 'SUPPORT')]").isEmpty());
        mockMvc.perform(get("/api/v1/backoffice/plan-requests?status=PENDING&channel=ONLINE").with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].storeId").value(online.id()))
                .andExpect(jsonPath("$.content[?(@.paymentChannel != 'ONLINE')]").isEmpty());
        mockMvc.perform(get("/api/v1/backoffice/plan-requests?channel=NOPE").with(superAdmin()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPendingOnlinePayment_isNeitherApprovedNorRejectedByHand() throws Exception {
        StoreDto store = activeStore("chman");
        Long id = createRequest(store);
        payOnline(store);
        String message = "Esta solicitud se paga en línea: el plan se activa solo cuando Wompi confirma el pago. "
                + "Si el local quiere pagar de otra forma, debe cancelarla y pedir ayuda a soporte.";

        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/approve").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"R-1\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(message));
        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/reject").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"no\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(message));

        assertEquals("PENDING", db().sql("SELECT status FROM plan_requests WHERE id = ?").param(id).query(String.class).single());
    }

    private void payOnline(StoreDto store) {
        db().sql("UPDATE plan_requests SET payment_channel = 'ONLINE' WHERE store_id = ?").param(store.id()).update();
    }

    @Test
    void backoffice_isForSuperAdminOnly() throws Exception {
        StoreDto store = activeStore("bo");
        Long id = createRequest(store);

        mockMvc.perform(get("/api/v1/backoffice/plan-requests").with(admin())).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/approve").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"R\"}")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/reject").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"R\"}")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(admin()))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"currentPeriodEnd\":null,\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        assertEquals("PENDING", db().sql("SELECT status FROM plan_requests WHERE id = ?").param(id).query(String.class).single());
    }

    private void insertRequest(Long storeId, String status, LocalDateTime createdAt) {
        db().sql("INSERT INTO plan_requests (store_id, plan_code, billing_cycle, amount, status, requested_by, created_at) "
                        + "VALUES (:s, 'PROTEST', 'MONTHLY', 100.00, :st, 'dueno', :c)")
                .param("s", storeId).param("st", status).param("c", createdAt).update();
    }

    // --- back office: approve / reject ---

    @Test
    void approve_changesThePlanOpensThePaidPeriodNotifiesAndResetsTheReminders() throws Exception {
        StoreDto store = activeStore("approve");
        Long id = createRequest(store);
        db().sql("UPDATE store_subscriptions SET last_notified_state = 'PAST_DUE', last_notified_period_end = CURRENT_TIMESTAMP "
                + "WHERE store_id = ?").param(store.id()).update();
        LocalDateTime trialEnd = subscriptionFacade.findForStore(store.id()).orElseThrow().currentPeriodEnd();

        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/approve").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"  TRF-123 \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value("root"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty())
                .andExpect(jsonPath("$.paymentReference").value("TRF-123"));

        assertEquals(PLAN, db().sql("SELECT plan_code FROM stores WHERE id = ?").param(store.id()).query(String.class).single());
        StoreSubscriptionDto sub = subscriptionFacade.findForStore(store.id()).orElseThrow();
        assertEquals(SubscriptionKind.PAID, sub.kind());
        assertEquals(SubscriptionStatus.ACTIVE, sub.status());
        assertEquals(trialEnd, sub.currentPeriodStart(), "paying before the trial ends does not lose days");
        assertEquals(trialEnd.plusMonths(1), sub.currentPeriodEnd());
        assertEquals(PLAN, sub.planCode());
        assertNull(sub.pendingRequest());
        assertNull(lastNotifiedState(store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ? AND type = 'PLAN_REQUEST_APPROVED' "
                + "AND link_path = '/plan'", store.id()));

        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/approve").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"OTRA\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/reject").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"tarde\"}"))
                .andExpect(status().isConflict());
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ?", store.id()));
    }

    @Test
    void approve_withBlankOrTooLongReference_is400_andUnknownRequestIs404() throws Exception {
        StoreDto store = activeStore("badref");
        Long id = createRequest(store);

        for (String json : new String[]{"{\"paymentReference\":\"  \"}", "{}", "{\"paymentReference\":\"" + "x".repeat(201) + "\"}"}) {
            mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/approve").with(superAdmin())
                    .contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/backoffice/plan-requests/999999/approve").with(superAdmin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"R\"}")).andExpect(status().isNotFound());
        assertEquals("PENDING", db().sql("SELECT status FROM plan_requests WHERE id = ?").param(id).query(String.class).single());
        assertEquals("BASIC", db().sql("SELECT plan_code FROM stores WHERE id = ?").param(store.id()).query(String.class).single());
    }

    @Test
    void reject_requiresAReason_notifiesTheStoreAndLeavesThePlanAlone() throws Exception {
        StoreDto store = activeStore("reject");
        Long id = createRequest(store);

        for (String json : new String[]{"{\"reason\":\" \"}", "{}", "{\"reason\":\"" + "x".repeat(501) + "\"}"}) {
            mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/reject").with(superAdmin())
                    .contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/reject").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"No llegó el pago\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("No llegó el pago"))
                .andExpect(jsonPath("$.reviewedBy").value("root"));

        assertEquals("BASIC", db().sql("SELECT plan_code FROM stores WHERE id = ?").param(store.id()).query(String.class).single());
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_REJECTED'",
                store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ? AND type = 'PLAN_REQUEST_REJECTED' "
                + "AND link_path = '/plan' AND message LIKE '%No llegó el pago%'", store.id()));
        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/reject").with(superAdmin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"otra vez\"}")).andExpect(status().isConflict());
    }

    // --- back office: payment reference warning ---

    /** Inserts a reviewed request as is (the reference is stored verbatim, spaces and case included). */
    private void insertReviewed(Long storeId, String status, String reference, LocalDateTime reviewedAt) {
        db().sql("INSERT INTO plan_requests (store_id, plan_code, billing_cycle, amount, status, requested_by, created_at, "
                        + "reviewed_by, reviewed_at, payment_reference) "
                        + "VALUES (:s, 'PROTEST', 'MONTHLY', 100.00, :st, 'dueno', :c, 'root', :r, :ref)")
                .param("s", storeId).param("st", status).param("c", reviewedAt.minusDays(1))
                .param("r", reviewedAt).param("ref", reference).update();
    }

    private String refTag(String name) {
        return "REF-" + name + "-" + System.nanoTime();
    }

    private String approveEventDetail(Long storeId) {
        return db().sql("SELECT detail FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'")
                .param(storeId).query(String.class).single();
    }

    /** The reference goes as a request parameter, so spaces and case reach the server untouched. */
    private static MockHttpServletRequestBuilder matchesOf(String reference) {
        return get("/api/v1/backoffice/plan-requests/reference-matches").param("reference", reference);
    }

    @Test
    void referenceMatches_ignoreCaseAndSurroundingSpaces_acrossStores_withTheMatchFields() throws Exception {
        StoreDto a = activeStore("refa");
        StoreDto b = activeStore("refb");
        String ref = refTag("case");
        insertReviewed(a.id(), "APPROVED", ref.toLowerCase(), LocalDateTime.of(2099, 1, 1, 10, 0));
        insertReviewed(b.id(), "APPROVED", "  " + ref + "   ", LocalDateTime.of(2099, 1, 2, 10, 0));
        insertReviewed(b.id(), "APPROVED", ref + "X", LocalDateTime.of(2099, 1, 3, 10, 0));

        mockMvc.perform(matchesOf("  " + ref + " ")
                        .with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].requestId").isNumber())
                .andExpect(jsonPath("$[0].storeId").value(b.id()))
                .andExpect(jsonPath("$[0].storeName").value("Tienda refb"))
                .andExpect(jsonPath("$[0].planCode").value(PLAN))
                .andExpect(jsonPath("$[0].planName").value("Pro test"))
                .andExpect(jsonPath("$[0].billingCycle").value("MONTHLY"))
                .andExpect(jsonPath("$[0].reviewedAt").value("2099-01-02T10:00:00"))
                .andExpect(jsonPath("$[1].storeId").value(a.id()))
                .andExpect(jsonPath("$[1].reviewedAt").value("2099-01-01T10:00:00"));
    }

    @Test
    void referenceMatches_countOnlyApprovedRequests() throws Exception {
        StoreDto store = activeStore("refstatus");
        String ref = refTag("status");
        insertReviewed(store.id(), "REJECTED", ref, LocalDateTime.of(2099, 2, 1, 10, 0));
        insertReviewed(store.id(), "CANCELED", ref, LocalDateTime.of(2099, 2, 2, 10, 0));
        insertReviewed(store.id(), "PENDING", ref, LocalDateTime.of(2099, 2, 3, 10, 0));

        mockMvc.perform(matchesOf(ref).with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());

        insertReviewed(store.id(), "APPROVED", ref, LocalDateTime.of(2099, 2, 4, 10, 0));
        mockMvc.perform(matchesOf(ref).with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reviewedAt").value("2099-02-04T10:00:00"));
    }

    @Test
    void referenceMatches_areNewestFirstAndCappedAtTen() throws Exception {
        StoreDto store = activeStore("refcap");
        String ref = refTag("cap");
        for (int day = 1; day <= 12; day++) {
            insertReviewed(store.id(), "APPROVED", ref, LocalDateTime.of(2099, 3, day, 10, 0));
        }

        mockMvc.perform(matchesOf(ref).with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$[0].reviewedAt").value("2099-03-12T10:00:00"))
                .andExpect(jsonPath("$[9].reviewedAt").value("2099-03-03T10:00:00"));
    }

    @Test
    void referenceMatches_withoutAMatch_isAnEmptyList() throws Exception {
        mockMvc.perform(matchesOf(refTag("none"))
                        .with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", true));
    }

    @Test
    void referenceMatches_withABlankOrMissingReference_is400WithTheSpanishMessage() throws Exception {
        mockMvc.perform(get("/api/v1/backoffice/plan-requests/reference-matches").with(superAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La referencia del pago es obligatoria"));
        for (String blank : new String[]{"", "  ", "\t"}) {
            mockMvc.perform(matchesOf(blank).with(superAdmin()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("La referencia del pago es obligatoria"));
        }
    }

    @Test
    void referenceMatches_isForSuperAdminOnly() throws Exception {
        for (String role : new String[]{"ADMINISTRATOR", "SUPERVISOR", "SELLER"}) {
            mockMvc.perform(matchesOf("X").with(user("u").roles(role))).andExpect(status().isForbidden());
        }
        mockMvc.perform(matchesOf("X")).andExpect(status().is4xxClientError());
    }

    @Test
    void referenceMatches_endpointDeclaresItsOwnSuperAdminGuard() throws Exception {
        var method = Class.forName("com.sciencebot.pos.subscriptions.internal.controllers.BackofficeSubscriptionController")
                .getMethod("referenceMatches", String.class);

        assertEquals("hasRole('SUPER_ADMIN')", method.getAnnotation(PreAuthorize.class).value());
    }

    @Test
    void approve_withARepeatedReference_succeedsAndTheEventCarriesTheMarkerWithTheCount() throws Exception {
        StoreDto previous = activeStore("refprev");
        StoreDto store = activeStore("refrepeat");
        String ref = refTag("repeat");
        insertReviewed(previous.id(), "APPROVED", ref, LocalDateTime.of(2099, 4, 1, 10, 0));
        insertReviewed(previous.id(), "APPROVED", " " + ref.toLowerCase() + " ", LocalDateTime.of(2099, 4, 2, 10, 0));
        insertReviewed(previous.id(), "REJECTED", ref, LocalDateTime.of(2099, 4, 3, 10, 0));
        Long id = createRequest(store);

        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/approve").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"" + ref + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.paymentReference").value(ref));

        String detail = approveEventDetail(store.id());
        assertTrue(detail.endsWith("referencia " + ref + " | referencia repetida (2)"), detail);
        assertEquals(PLAN, db().sql("SELECT plan_code FROM stores WHERE id = ?").param(store.id()).query(String.class).single());
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ? AND type = 'PLAN_REQUEST_APPROVED'",
                store.id()));
    }

    @Test
    void approve_withAFirstTimeReference_hasNoMarker_andThePendingRequestOfThatReferenceDoesNotCountAsRepeated() throws Exception {
        StoreDto other = activeStore("reffirstother");
        StoreDto store = activeStore("reffirst");
        String ref = refTag("first");
        insertReviewed(other.id(), "REJECTED", ref, LocalDateTime.of(2099, 5, 1, 10, 0));
        Long id = createRequest(store);

        mockMvc.perform(post("/api/v1/backoffice/plan-requests/" + id + "/approve").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paymentReference\":\"" + ref + "\"}"))
                .andExpect(status().isOk());

        String detail = approveEventDetail(store.id());
        assertFalse(detail.contains("repetida"), detail);
        assertTrue(detail.endsWith("referencia " + ref), detail);
    }

    // --- back office: manual period ---

    @Test
    void putPeriod_withADate_isPaidUntilTheEndOfThatDay_andGetReadsItBack() throws Exception {
        StoreDto store = activeStore("put");
        db().sql("UPDATE store_subscriptions SET last_notified_state = 'PAST_DUE' WHERE store_id = ?").param(store.id()).update();

        mockMvc.perform(put("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPeriodEnd\":\"2099-01-31\",\"reason\":\"Pago por transferencia\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("PAID"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currentPeriodEnd").value("2099-01-31T23:59:59"))
                .andExpect(jsonPath("$.planCode").value("BASIC"));

        mockMvc.perform(get("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentPeriodEnd").value("2099-01-31T23:59:59"));
        assertNull(lastNotifiedState(store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'PERIOD_SET' "
                + "AND detail LIKE '%Pago por transferencia%'", store.id()));
    }

    @Test
    void putPeriod_withNull_isCourtesyWithoutEnd() throws Exception {
        StoreDto store = activeStore("courtesy");

        mockMvc.perform(put("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"currentPeriodEnd\":null,\"reason\":\"Cortesía\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("COURTESY"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currentPeriodEnd").doesNotExist())
                .andExpect(jsonPath("$.graceEndsAt").doesNotExist());
    }

    @Test
    void putPeriod_requiresAReason_unknownStoreIs404_andAMissingRowIsCreated() throws Exception {
        StoreDto store = activeStore("missing");
        for (String json : new String[]{"{\"currentPeriodEnd\":null,\"reason\":\" \"}", "{\"currentPeriodEnd\":null}",
                "{\"currentPeriodEnd\":\"nope\",\"reason\":\"x\"}"}) {
            mockMvc.perform(put("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(superAdmin())
                    .contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(put("/api/v1/backoffice/stores/999999/subscription").with(superAdmin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"currentPeriodEnd\":null,\"reason\":\"x\"}"))
                .andExpect(status().isNotFound());

        entityManager.flush();
        entityManager.clear();
        db().sql("DELETE FROM subscription_events WHERE store_id = ?").param(store.id()).update();
        db().sql("DELETE FROM store_subscriptions WHERE store_id = ?").param(store.id()).update();
        mockMvc.perform(get("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(superAdmin()))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/backoffice/stores/" + store.id() + "/subscription").with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"currentPeriodEnd\":\"2099-06-30\",\"reason\":\"Alta manual\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("PAID"));
        assertEquals(1L, count("SELECT COUNT(*) FROM store_subscriptions WHERE store_id = ?", store.id()));
    }
}
