package com.sciencebot.pos.subscriptions;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Approving a pending store opens its trial in the same transaction; "Mi plan" reads it back. */
@SpringBootTest
@Transactional
class SubscriptionApprovalIntegrationTest {

    @Autowired private StoreFacade storeFacade;
    @Autowired private SubscriptionFacade subscriptionFacade;
    @Autowired private JdbcClient jdbc;
    @Autowired private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private StoreDto pendingStore(String tag) {
        return storeFacade.createStore(new CreateStoreCommand("Tienda " + tag, null, null,
                tag + "@subscriptions.test", null, null, null));
    }

    private long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    @Test
    void approvingAPendingStore_opensAnEightDayTrialAndRecordsTheEvent() {
        StoreDto store = pendingStore("approve");
        assertTrue(subscriptionFacade.findForStore(store.id()).isEmpty(), "a pending store has no subscription yet");

        LocalDateTime before = LocalDateTime.now();
        storeFacade.changeStatus(store.id(), "ACTIVE");
        LocalDateTime after = LocalDateTime.now();

        StoreSubscriptionDto subscription = subscriptionFacade.findForStore(store.id()).orElseThrow();
        assertEquals(SubscriptionStatus.TRIALING, subscription.status());
        assertEquals(SubscriptionKind.TRIAL, subscription.kind());
        assertEquals("BASIC", subscription.planCode(), "the trial does not change the store plan");
        assertFalse(subscription.currentPeriodStart().isBefore(before.minusSeconds(1)));
        assertFalse(subscription.currentPeriodStart().isAfter(after.plusSeconds(1)));
        assertEquals(Duration.ofDays(8), Duration.between(subscription.currentPeriodStart(), subscription.currentPeriodEnd()));
        assertEquals(subscription.currentPeriodEnd().plusDays(3), subscription.graceEndsAt());
        assertEquals("BASIC", jdbc.sql("SELECT plan_code FROM stores WHERE id = :id").param("id", store.id())
                .query(String.class).single());
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'TRIAL_STARTED'",
                store.id()));
    }

    @Test
    void approvingARejectedStoreDirectly_opensAnEightDayTrialAndRecordsTheEvent() {
        StoreDto store = pendingStore("rejected");
        storeFacade.changeStatus(store.id(), "REJECTED");
        assertTrue(subscriptionFacade.findForStore(store.id()).isEmpty(), "a rejected store has no subscription");

        storeFacade.changeStatus(store.id(), "ACTIVE");

        StoreSubscriptionDto subscription = subscriptionFacade.findForStore(store.id()).orElseThrow();
        assertEquals(SubscriptionStatus.TRIALING, subscription.status());
        assertEquals(SubscriptionKind.TRIAL, subscription.kind());
        assertEquals(Duration.ofDays(8), Duration.between(subscription.currentPeriodStart(), subscription.currentPeriodEnd()));
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'TRIAL_STARTED'",
                store.id()));
    }

    @Test
    void reactivatingOrRepeatingAnApproval_doesNotOpenASecondTrial() {
        StoreDto store = pendingStore("reapprove");
        storeFacade.changeStatus(store.id(), "ACTIVE");
        LocalDateTime firstEnd = subscriptionFacade.findForStore(store.id()).orElseThrow().currentPeriodEnd();

        storeFacade.changeStatus(store.id(), "SUSPENDED");
        storeFacade.changeStatus(store.id(), "ACTIVE");
        storeFacade.changeStatus(store.id(), "ACTIVE");

        assertEquals(1L, count("SELECT COUNT(*) FROM store_subscriptions WHERE store_id = ?", store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ?", store.id()));
        assertEquals(firstEnd, subscriptionFacade.findForStore(store.id()).orElseThrow().currentPeriodEnd());
    }

    @Test
    void approvingAStoreThatAlreadyHasASubscription_keepsItAndOpensNoTrial() {
        StoreDto store = pendingStore("existing");
        jdbc.sql("INSERT INTO store_subscriptions (store_id, kind, current_period_start, current_period_end, created_at, updated_at) "
                + "VALUES (:id, 'COURTESY', CURRENT_TIMESTAMP, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .param("id", store.id()).update();

        storeFacade.changeStatus(store.id(), "ACTIVE");

        StoreSubscriptionDto subscription = subscriptionFacade.findForStore(store.id()).orElseThrow();
        assertEquals(SubscriptionKind.COURTESY, subscription.kind());
        assertEquals(0L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ?", store.id()));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void getMe_returnsTheTrialOfTheStoreInContext_withoutAPendingRequest() throws Exception {
        StoreDto store = pendingStore("me");
        storeFacade.changeStatus(store.id(), "ACTIVE");
        TenantContext.setStoreId(store.id());

        mockMvc.perform(get("/api/v1/subscriptions/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storeId").value(store.id()))
                .andExpect(jsonPath("$.status").value("TRIALING"))
                .andExpect(jsonPath("$.kind").value("TRIAL"))
                .andExpect(jsonPath("$.planCode").value("BASIC"))
                .andExpect(jsonPath("$.currentPeriodStart").isNotEmpty())
                .andExpect(jsonPath("$.currentPeriodEnd").isNotEmpty())
                .andExpect(jsonPath("$.graceEndsAt").isNotEmpty())
                .andExpect(jsonPath("$.pendingRequest").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "SELLER")
    void getMe_isOpenToAnyRoleOfTheStore_andShowsAPendingRequest() throws Exception {
        StoreDto store = pendingStore("pending");
        storeFacade.changeStatus(store.id(), "ACTIVE");
        jdbc.sql("INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price) "
                + "SELECT 'PROTEST', 'Pro test', 4, 99, 100 WHERE NOT EXISTS (SELECT 1 FROM plans WHERE code = 'PROTEST')").update();
        jdbc.sql("INSERT INTO plan_requests (store_id, plan_code, billing_cycle, amount, status, requested_by, created_at) "
                + "VALUES (:id, 'PROTEST', 'MONTHLY', 100.00, 'PENDING', 'dueno', CURRENT_TIMESTAMP)")
                .param("id", store.id()).update();
        TenantContext.setStoreId(store.id());

        mockMvc.perform(get("/api/v1/subscriptions/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingRequest.planCode").value("PROTEST"))
                .andExpect(jsonPath("$.pendingRequest.billingCycle").value("MONTHLY"))
                .andExpect(jsonPath("$.pendingRequest.status").value("PENDING"))
                .andExpect(jsonPath("$.pendingRequest.storeName").value("Tienda pending"))
                .andExpect(jsonPath("$.pendingRequest.amount").value(100.00));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRATOR")
    void getMe_withoutASubscriptionOrWithoutAStore_is404() throws Exception {
        StoreDto store = pendingStore("none");
        TenantContext.setStoreId(store.id());
        mockMvc.perform(get("/api/v1/subscriptions/me")).andExpect(status().isNotFound());

        TenantContext.clear();
        mockMvc.perform(get("/api/v1/subscriptions/me")).andExpect(status().isNotFound());
    }

    @Test
    void getMe_requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/subscriptions/me")).andExpect(status().is4xxClientError());
    }
}
