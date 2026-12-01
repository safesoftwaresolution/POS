package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V50 creates the subscription tables and gives the stores that already operate a courtesy without an end. */
class V50MigrationSqlTest {

    private static final String BACKFILL_URL = "jdbc:h2:mem:v50_backfill_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
    private static final String SCHEMA_URL = "jdbc:h2:mem:v50_schema_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String url, String target) {
        return Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    private static long count(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }

    private static void insertStore(Statement st, String name, String status) throws Exception {
        st.executeUpdate("INSERT INTO stores (name, email, tax_id, status, email_verified, plan_code, created_at, updated_at) "
                + "VALUES ('" + name + "', '" + name + "@test.com', '900', '" + status + "', TRUE, 'PRO', "
                + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    @Test
    void existingStoresThatOperateGetACourtesyWithoutEnd_andTheRestGetNothing() throws Exception {
        flyway(BACKFILL_URL, "49").migrate();
        try (Connection conn = DriverManager.getConnection(BACKFILL_URL, "sa", ""); Statement st = conn.createStatement()) {
            // H2 2.4.x fails validating a CHECK ... IN (...) from a connection other than the one that created it.
            st.executeUpdate("ALTER TABLE stores DROP CONSTRAINT IF EXISTS CK_stores_status");
            insertStore(st, "active", "ACTIVE");
            insertStore(st, "suspended", "SUSPENDED");
            insertStore(st, "inactive", "INACTIVE");
            insertStore(st, "pending", "PENDING_VERIFICATION");
            insertStore(st, "rejected", "REJECTED");
            long storesBefore = count(st, "SELECT COUNT(*) FROM stores");
            long plansBefore = count(st, "SELECT COUNT(*) FROM plans");
            // The seed store of the earlier migrations is ACTIVE too: it also gets its courtesy.
            long operating = count(st, "SELECT COUNT(*) FROM stores WHERE status IN ('ACTIVE', 'SUSPENDED', 'INACTIVE')");
            assertEquals(3 + count(st, "SELECT COUNT(*) FROM stores WHERE email NOT LIKE '%@test.com' "
                    + "AND status IN ('ACTIVE', 'SUSPENDED', 'INACTIVE')"), operating);

            flyway(BACKFILL_URL, "50").migrate();

            assertEquals(operating, count(st, "SELECT COUNT(*) FROM store_subscriptions"));
            try (ResultSet rs = st.executeQuery("SELECT s.name, ss.kind, ss.current_period_start, ss.current_period_end, "
                    + "ss.last_notified_state, ss.last_notified_period_end, ss.created_at, ss.updated_at "
                    + "FROM store_subscriptions ss JOIN stores s ON s.id = ss.store_id "
                    + "WHERE s.email LIKE '%@test.com' ORDER BY s.name")) {
                for (String name : new String[]{"active", "inactive", "suspended"}) {
                    assertTrue(rs.next(), name);
                    assertEquals(name, rs.getString("name"));
                    assertEquals("COURTESY", rs.getString("kind"), name);
                    assertNotNull(rs.getTimestamp("current_period_start"), name);
                    assertNull(rs.getTimestamp("current_period_end"), name);
                    assertNull(rs.getString("last_notified_state"), name);
                    assertNull(rs.getTimestamp("last_notified_period_end"), name);
                    assertNotNull(rs.getTimestamp("created_at"), name);
                    assertNotNull(rs.getTimestamp("updated_at"), name);
                }
                assertFalse(rs.next());
            }
            assertEquals(operating, count(st, "SELECT COUNT(*) FROM subscription_events"));
            assertEquals(operating, count(st, "SELECT COUNT(*) FROM subscription_events e JOIN store_subscriptions ss "
                    + "ON ss.store_id = e.store_id WHERE e.event_type = 'BACKFILLED' AND e.performed_by = 'system' "
                    + "AND e.detail IS NOT NULL"));
            assertEquals(0, count(st, "SELECT COUNT(*) FROM store_subscriptions ss JOIN stores s ON s.id = ss.store_id "
                    + "WHERE s.status IN ('PENDING_VERIFICATION', 'REJECTED')"));
            assertEquals(0, count(st, "SELECT COUNT(*) FROM plan_requests"));

            // Plans and stores are untouched.
            assertEquals(storesBefore, count(st, "SELECT COUNT(*) FROM stores"));
            assertEquals(plansBefore, count(st, "SELECT COUNT(*) FROM plans"));
            assertEquals(5, count(st, "SELECT COUNT(*) FROM stores WHERE plan_code = 'PRO' AND email LIKE '%@test.com'"));
        }
    }

    @Test
    void planRequestsTable_hasTheDecimalAmountAndTheListingIndexes() throws Exception {
        flyway(SCHEMA_URL, "50").migrate();
        try (Connection conn = DriverManager.getConnection(SCHEMA_URL, "sa", ""); Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT DATA_TYPE, NUMERIC_PRECISION, NUMERIC_SCALE, IS_NULLABLE "
                    + "FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = 'PLAN_REQUESTS' AND COLUMN_NAME = 'AMOUNT'")) {
                assertTrue(rs.next());
                assertEquals("NUMERIC", rs.getString("DATA_TYPE"));
                assertEquals(12, rs.getInt("NUMERIC_PRECISION"));
                assertEquals(2, rs.getInt("NUMERIC_SCALE"));
                assertEquals("NO", rs.getString("IS_NULLABLE"));
            }
            assertEquals(2, count(st, "SELECT COUNT(DISTINCT INDEX_NAME) FROM INFORMATION_SCHEMA.INDEXES "
                    + "WHERE TABLE_NAME = 'PLAN_REQUESTS' AND UPPER(INDEX_NAME) IN "
                    + "('IDX_PLAN_REQUESTS_STATUS_CREATED', 'IDX_PLAN_REQUESTS_STORE_STATUS')"));
            // One subscription per store: the store id is the primary key.
            assertEquals(1, count(st, "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS "
                    + "WHERE TABLE_NAME = 'STORE_SUBSCRIPTIONS' AND CONSTRAINT_TYPE = 'PRIMARY KEY'"));
        }
    }
}
