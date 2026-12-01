package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreFacade;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The daily job against the real database with a fixed clock: query, lock, notifications and the two columns. */
@SpringBootTest(properties = "subscriptions.reminders.enabled=true")
@Transactional
class SubscriptionReminderIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 8, 0, 0);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        SubscriptionPolicy fixedPolicy() {
            return new SubscriptionPolicy(Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), 8, 3);
        }
    }

    @Autowired private SubscriptionReminderJob job;
    @Autowired private StoreFacade storeFacade;
    @Autowired private JdbcClient jdbc;
    @Autowired private EntityManager entityManager;

    private long store(String tag, String kind, LocalDateTime end) {
        long id = storeFacade.createStore(new CreateStoreCommand("Tienda " + tag, null, null,
                tag + "@reminders.test", null, null, null)).id();
        jdbc.sql("INSERT INTO store_subscriptions (store_id, kind, current_period_start, current_period_end, created_at, updated_at) "
                        + "VALUES (:id, :kind, :start, :end, :start, :start)")
                .param("id", id).param("kind", kind)
                .param("start", Timestamp.valueOf(NOW.minusDays(30)))
                .param("end", end == null ? null : Timestamp.valueOf(end))
                .update();
        return id;
    }

    private List<Map<String, Object>> notifications(long storeId) {
        return jdbc.sql("SELECT type, title, link_path FROM notifications WHERE store_id = :id ORDER BY id")
                .param("id", storeId).query().listOfRows();
    }

    private Map<String, Object> subscription(long storeId) {
        entityManager.flush();
        return jdbc.sql("SELECT kind, current_period_end, last_notified_state, last_notified_period_end "
                        + "FROM store_subscriptions WHERE store_id = :id")
                .param("id", storeId).query().singleRow();
    }

    @Test
    void runOnce_notifiesEachStoreOnceForItsHighestState_andRecordsTheColumns() {
        long endingSoon = store("soon", "PAID", NOW.plusDays(1));
        long pastDue = store("due", "TRIAL", NOW.minusDays(1));
        long readOnly = store("readonly", "PAID", NOW.minusDays(10));
        long courtesy = store("courtesy", "COURTESY", null);
        long far = store("far", "PAID", NOW.plusDays(10));

        int notified = job.runOnce();

        assertTrue(notified >= 3, "at least the three stores of this test were notified");
        assertEquals(List.of("SUBSCRIPTION_ENDING_SOON"), notifications(endingSoon).stream().map(r -> r.get("type")).toList());
        assertEquals(List.of("SUBSCRIPTION_PAST_DUE"), notifications(pastDue).stream().map(r -> r.get("type")).toList());
        assertEquals(List.of("SUBSCRIPTION_READ_ONLY"), notifications(readOnly).stream().map(r -> r.get("type")).toList());
        assertEquals("/plan", notifications(readOnly).get(0).get("link_path"));
        assertEquals("Tu local está en solo lectura", notifications(readOnly).get(0).get("title"));
        assertTrue(notifications(courtesy).isEmpty());
        assertTrue(notifications(far).isEmpty());

        Map<String, Object> soon = subscription(endingSoon);
        assertEquals("ENDING_SOON", soon.get("last_notified_state"));
        assertEquals(Timestamp.valueOf(NOW.plusDays(1)), soon.get("last_notified_period_end"));
        assertEquals("PAID", soon.get("kind"));
        assertEquals(Timestamp.valueOf(NOW.plusDays(1)), soon.get("current_period_end"));
        assertEquals("READ_ONLY", subscription(readOnly).get("last_notified_state"));
        assertEquals(null, subscription(courtesy).get("last_notified_state"));
        assertEquals(null, subscription(far).get("last_notified_state"));
    }

    @Test
    void runOnce_aSecondRunSendsNothingNew_andAResetColumnsNewPeriodNotifiesAgain() {
        long id = store("repeat", "PAID", NOW.plusDays(1));
        job.runOnce();
        entityManager.flush();
        entityManager.clear();

        job.runOnce();
        assertEquals(1, notifications(id).size());

        // an approval renews the period and resets both columns; the new period ends soon again
        jdbc.sql("UPDATE store_subscriptions SET current_period_end = :end, last_notified_state = NULL, "
                        + "last_notified_period_end = NULL WHERE store_id = :id")
                .param("end", Timestamp.valueOf(NOW.plusHours(30))).param("id", id).update();
        entityManager.flush();
        entityManager.clear();

        job.runOnce();
        assertEquals(2, notifications(id).size());
        assertEquals(Timestamp.valueOf(NOW.plusHours(30)), subscription(id).get("last_notified_period_end"));
    }
}
