package com.sciencebot.pos.stores;

import com.sciencebot.pos.stores.internal.repositories.PlanRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Real threads against the real database (no test transaction, so every PUT commits on its own): edits of the same
 * plan replace the whole content one at a time. A request that loses the race must still answer 200 (never a 409 from
 * the unique key or a 500 from a pack the other request already deleted) and the final plan must be the content of
 * ONE request, not the name of one and the packs of another.
 */
@SpringBootTest
class PlanUpdateConcurrencyTest {

    private static final String PLAN = "ZZCONCPLAN";
    private static final String OTHER_PLAN = "ZZCONCOTHER";
    private static final int THREADS = 8;
    private static final int ROUNDS = 12;

    @Autowired private WebApplicationContext context;
    @Autowired private JdbcClient jdbc;
    @Autowired private PlanRepository planRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    private MockMvc mockMvc;

    @BeforeEach
    void seed() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        cleanUp();
        for (String code : List.of(PLAN, OTHER_PLAN)) {
            jdbc.sql("INSERT INTO plans (code, name, max_additional_users, sort_order, billing_included) "
                    + "VALUES (?, 'Sembrado', 2, 9000, FALSE)").param(code).update();
            jdbc.sql("INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES (?, 60, 26000.00)").param(code).update();
            jdbc.sql("INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES (?, 140, 60000.00)").param(code).update();
        }
    }

    @AfterEach
    void cleanUp() {
        for (String code : List.of(PLAN, OTHER_PLAN)) {
            jdbc.sql("DELETE FROM plan_extra_packs WHERE plan_code = ?").param(code).update();
            jdbc.sql("DELETE FROM plans WHERE code = ?").param(code).update();
        }
    }

    /** A request whose every field carries the marker k, so a mix of two requests is visible in the final state. */
    private static String body(int k) {
        return "{\"name\":\"Plan-" + k + "\",\"maxAdditionalUsers\":" + k + ",\"monthlyPrice\":" + (1000 + k)
                + ",\"yearlyPrice\":" + (2000 + k) + ",\"includedDocumentsPerYear\":" + (100 + k)
                + ",\"billingIncluded\":" + (k % 2 == 0)
                // documents 60 is shared by every request: concurrent inserts would collide on the unique key.
                + ",\"extraPacks\":[{\"documents\":60,\"price\":" + (6000 + k) + "},{\"documents\":" + (1000 + k)
                + ",\"price\":" + k + "}]}";
    }

    private int putPlan(String code, String body) throws Exception {
        return mockMvc.perform(put("/api/v1/backoffice/plans/" + code).with(user("superadmin").roles("SUPER_ADMIN"))
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getStatus();
    }

    private void assertCoherentFinalState(String code, List<Integer> markers) {
        var plan = jdbc.sql("SELECT name, max_additional_users, monthly_price, yearly_price, "
                + "included_documents_per_year, billing_included FROM plans WHERE code = ?").param(code)
                .query((rs, n) -> new Object[]{rs.getString(1), rs.getInt(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getInt(5), rs.getBoolean(6)}).single();
        int k = Integer.parseInt(((String) plan[0]).substring("Plan-".length()));
        assertTrue(markers.contains(k), "the name must come from one of the requests: " + plan[0]);
        assertEquals(k, plan[1], "users of request " + k);
        assertEquals(0, new BigDecimal(1000 + k).compareTo((BigDecimal) plan[2]), "monthly price of request " + k);
        assertEquals(0, new BigDecimal(2000 + k).compareTo((BigDecimal) plan[3]), "yearly price of request " + k);
        assertEquals(100 + k, plan[4], "documents of request " + k);
        assertEquals(k % 2 == 0, plan[5], "billing of request " + k);
        List<String> packs = jdbc.sql("SELECT documents, price FROM plan_extra_packs WHERE plan_code = ? ORDER BY documents")
                .param(code).query((rs, n) -> rs.getInt(1) + "x" + rs.getBigDecimal(2).toPlainString()).list();
        assertEquals(List.of("60x" + (6000 + k) + ".00", (1000 + k) + "x" + k + ".00"), packs, "packs of request " + k);
    }

    @Test
    void concurrentPutsOnTheSamePlan_allAnswer200_andLeaveTheContentOfOneRequest() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                CountDownLatch ready = new CountDownLatch(THREADS);
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Integer>> statuses = new ArrayList<>();
                List<Integer> markers = new ArrayList<>();
                for (int t = 0; t < THREADS; t++) {
                    int k = round * THREADS + t + 1;
                    markers.add(k);
                    statuses.add(pool.submit(() -> {
                        ready.countDown();
                        start.await();
                        return putPlan(PLAN, body(k));
                    }));
                }
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                start.countDown();
                for (Future<Integer> status : statuses) {
                    assertEquals(200, status.get(60, TimeUnit.SECONDS), "round " + round + ": every concurrent PUT is a 200");
                }
                assertCoherentFinalState(PLAN, markers);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void anEditHoldingThePlanLock_blocksAnotherEditOfTheSamePlan_butNotOfAnotherPlan() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            // Stands for an edit in progress: it holds the row lock of PLAN until released.
            Future<?> holder = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                planRepository.findByCodeForUpdate(PLAN).orElseThrow();
                locked.countDown();
                try {
                    release.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertTrue(locked.await(10, TimeUnit.SECONDS));

            Future<Integer> samePlan = pool.submit(() -> putPlan(PLAN, body(1)));
            Future<Integer> otherPlan = pool.submit(() -> putPlan(OTHER_PLAN, body(2)));

            assertEquals(200, otherPlan.get(10, TimeUnit.SECONDS), "another plan is not blocked");
            assertThrows(TimeoutException.class, () -> samePlan.get(700, TimeUnit.MILLISECONDS),
                    "the same plan waits for the lock");

            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
            assertEquals(200, samePlan.get(10, TimeUnit.SECONDS));
            assertCoherentFinalState(PLAN, List.of(1));
            assertCoherentFinalState(OTHER_PLAN, List.of(2));
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
