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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Real threads against the real database (no test transaction, so every call commits on its own): the decisions on
 * a store's plan requests must run one at a time per store. The outcome of the loser is the point: a 409, never a
 * second period and never two PENDING requests.
 */
@SpringBootTest
class PlanRequestConcurrencyTest {

    private static final String PLAN = "CONCPLAN";

    @Autowired private SubscriptionFacade subscriptionFacade;
    @Autowired private StoreFacade storeFacade;
    @Autowired private JdbcClient jdbc;

    private StoreDto store;

    @BeforeEach
    void createStoreWithATrial() {
        jdbc.sql("INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price, yearly_price) "
                + "SELECT 'CONCPLAN', 'Concurrente', 4, 98, 100, 1000 WHERE NOT EXISTS (SELECT 1 FROM plans WHERE code = 'CONCPLAN')")
                .update();
        store = storeFacade.createStore(new CreateStoreCommand("Tienda concurrente " + System.nanoTime(), null, null,
                "conc" + System.nanoTime() + "@subscriptions.test", null, null, null));
        storeFacade.changeStatus(store.id(), "ACTIVE");
    }

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        for (String table : List.of("notifications", "plan_requests", "subscription_events", "store_subscriptions")) {
            jdbc.sql("DELETE FROM " + table + " WHERE store_id = ?").param(store.id()).update();
        }
        storeFacade.deleteStore(store.id(), store.name());
        jdbc.sql("DELETE FROM plans WHERE code = ?").param(PLAN).update();
    }

    private long count(String sql, Object... params) {
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    private Long pendingRequest() {
        TenantContext.setStoreId(store.id());
        try {
            return subscriptionFacade.requestPlan(new CreatePlanRequestCommand(PLAN, BillingCycle.MONTHLY)).id();
        } finally {
            TenantContext.clear();
        }
    }

    /** Runs every task at the same moment in its own thread; true = succeeded, false = rejected with a 409. */
    private List<Boolean> runTogether(List<Callable<Void>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (Callable<Void> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    task.call();
                    return true;
                } catch (IllegalStateException conflict) {
                    return false; // the 409 the controller would answer
                } finally {
                    TenantContext.clear();
                }
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        List<Boolean> results = new ArrayList<>();
        for (Future<Boolean> future : futures) {
            results.add(future.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return results;
    }

    @Test
    void twoApprovalsOfTheSameRequest_oneSucceeds_theOtherConflicts_andOnlyOnePeriodOpens() throws Exception {
        Long requestId = pendingRequest();
        LocalDateTime trialEnd = subscriptionFacade.findForStore(store.id()).orElseThrow().currentPeriodEnd();

        List<Boolean> results = runTogether(List.of(
                () -> { subscriptionFacade.approveRequest(requestId, new ApprovePlanRequestCommand("REF-A")); return null; },
                () -> { subscriptionFacade.approveRequest(requestId, new ApprovePlanRequestCommand("REF-B")); return null; }));

        assertEquals(1, results.stream().filter(ok -> ok).count(), "exactly one approval succeeds");
        assertEquals(1, results.stream().filter(ok -> !ok).count(), "the other one is a conflict");
        StoreSubscriptionDto subscription = subscriptionFacade.findForStore(store.id()).orElseThrow();
        assertEquals(trialEnd.plusMonths(1), subscription.currentPeriodEnd(), "one month, not two");
        assertEquals(SubscriptionKind.PAID, subscription.kind());
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ? AND type = 'PLAN_REQUEST_APPROVED'",
                store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM plan_requests WHERE store_id = ? AND status = 'APPROVED'", store.id()));
    }

    @Test
    void anApprovalAndARejectionOfTheSameRequest_oneWins() throws Exception {
        Long requestId = pendingRequest();

        List<Boolean> results = runTogether(List.of(
                () -> { subscriptionFacade.approveRequest(requestId, new ApprovePlanRequestCommand("REF-A")); return null; },
                () -> { subscriptionFacade.rejectRequest(requestId, new RejectPlanRequestCommand("No pagó")); return null; }));

        assertEquals(1, results.stream().filter(ok -> ok).count());
        long approved = count("SELECT COUNT(*) FROM plan_requests WHERE id = ? AND status = 'APPROVED'", requestId);
        long rejected = count("SELECT COUNT(*) FROM plan_requests WHERE id = ? AND status = 'REJECTED'", requestId);
        assertEquals(1L, approved + rejected);
        assertEquals(1L, count("SELECT COUNT(*) FROM notifications WHERE store_id = ?", store.id()));
        assertEquals(approved, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'REQUEST_APPROVED'",
                store.id()));
    }

    @Test
    void twoCreatesForTheSameStore_leaveExactlyOnePendingRequest() throws Exception {
        Callable<Void> create = () -> {
            TenantContext.setStoreId(store.id());
            subscriptionFacade.requestPlan(new CreatePlanRequestCommand(PLAN, BillingCycle.MONTHLY));
            return null;
        };

        List<Boolean> results = runTogether(List.of(create, create));

        assertEquals(1, results.stream().filter(ok -> ok).count(), "exactly one create succeeds");
        assertEquals(1, results.stream().filter(ok -> !ok).count(), "the other one is a conflict");
        assertEquals(1L, count("SELECT COUNT(*) FROM plan_requests WHERE store_id = ? AND status = 'PENDING'", store.id()));
        assertEquals(1L, count("SELECT COUNT(*) FROM subscription_events WHERE store_id = ? AND event_type = 'PLAN_REQUESTED'",
                store.id()));
    }
}
