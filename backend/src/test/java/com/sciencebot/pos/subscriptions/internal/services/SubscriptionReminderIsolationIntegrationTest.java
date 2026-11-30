package com.sciencebot.pos.subscriptions.internal.services;

import com.sciencebot.pos.notifications.CreateNotificationCommand;
import com.sciencebot.pos.notifications.NotificationFacade;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

/**
 * Guards the per-store transaction of the daily job with REAL commits (no test transaction): when the notification of
 * one store fails, that store rolls back alone and the other stores keep their reminder and their two columns. If the
 * job ran everything in one transaction, the failure would mark it rollback-only and lose the healthy stores.
 */
@SpringBootTest(properties = "subscriptions.reminders.enabled=true")
class SubscriptionReminderIsolationIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 8, 0, 0);
    private static final LocalDateTime END = NOW.plusDays(1);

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
    @MockitoSpyBean private NotificationFacade notifications;

    private final List<Long> createdStores = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdStores) {
            jdbc.sql("DELETE FROM notifications WHERE store_id = :id").param("id", id).update();
            jdbc.sql("DELETE FROM store_subscriptions WHERE store_id = :id").param("id", id).update();
            jdbc.sql("DELETE FROM stores WHERE id = :id").param("id", id).update();
        }
    }

    private long qualifyingStore(String tag) {
        long id = storeFacade.createStore(new CreateStoreCommand("Aislamiento " + tag, null, null,
                tag + "-" + UUID.randomUUID() + "@isolation.test", null, null, null)).id();
        createdStores.add(id);
        jdbc.sql("INSERT INTO store_subscriptions (store_id, kind, current_period_start, current_period_end, created_at, updated_at) "
                        + "VALUES (:id, 'PAID', :start, :end, :start, :start)")
                .param("id", id)
                .param("start", Timestamp.valueOf(NOW.minusDays(30)))
                .param("end", Timestamp.valueOf(END))
                .update();
        return id;
    }

    private long notificationCount(long storeId) {
        return jdbc.sql("SELECT COUNT(*) FROM notifications WHERE store_id = :id").param("id", storeId)
                .query(Long.class).single();
    }

    private Map<String, Object> columns(long storeId) {
        return jdbc.sql("SELECT last_notified_state, last_notified_period_end FROM store_subscriptions WHERE store_id = :id")
                .param("id", storeId).query().singleRow();
    }

    @Test
    void aStoreWhoseNotificationFails_doesNotRollBackTheRemindersOfTheOthers() {
        long failing = qualifyingStore("fail");
        long healthy = qualifyingStore("ok");
        doThrow(new IllegalStateException("boom")).when(notifications)
                .createNotification(argThat((CreateNotificationCommand c) -> c != null && c.storeId().equals(failing)));

        assertDoesNotThrow(job::scheduledRun);

        assertEquals(1L, notificationCount(healthy), "the healthy store's notification is committed");
        Map<String, Object> healthyColumns = columns(healthy);
        assertEquals("ENDING_SOON", healthyColumns.get("last_notified_state"));
        assertEquals(Timestamp.valueOf(END), healthyColumns.get("last_notified_period_end"));

        assertEquals(0L, notificationCount(failing), "the failing store has no notification");
        Map<String, Object> failingColumns = columns(failing);
        assertNull(failingColumns.get("last_notified_state"));
        assertNull(failingColumns.get("last_notified_period_end"));
    }
}
