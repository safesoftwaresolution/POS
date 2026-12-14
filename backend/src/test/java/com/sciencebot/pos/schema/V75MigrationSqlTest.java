package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * V75 adds the yearly document quota. Production invoices already issued or waiting count from when they started,
 * and every pool whose invoicing is active (or suspended) starts its year at its earliest billing configuration.
 */
class V75MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v75_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void backfillsUsageAndThePoolsOfStoresThatAlreadyInvoice() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("74").load().migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            // H2 bug: a CHECK ... IN created by another connection rejects valid rows; they are not what this tests.
            java.util.List<String[]> checks = new java.util.ArrayList<>();
            try (ResultSet rs = st.executeQuery("SELECT TABLE_NAME, CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS "
                    + "WHERE CONSTRAINT_TYPE = 'CHECK' AND TABLE_NAME IN "
                    + "('STORES', 'BUSINESSES', 'STORE_BILLING_CONFIG', 'ELECTRONIC_INVOICES')")) {
                while (rs.next()) checks.add(new String[] {rs.getString(1), rs.getString(2)});
            }
            for (String[] check : checks) {
                st.execute("ALTER TABLE " + check[0] + " DROP CONSTRAINT \"" + check[1] + "\"");
            }
            for (int id : new int[] {10, 11, 20, 30}) {
                st.execute("INSERT INTO stores(id,name,email,created_at,updated_at) VALUES (" + id + ",'S" + id
                        + "','s" + id + "@local.test',NOW(),NOW())");
            }
            // Store 11 is a branch of store 10: they are one pool.
            st.execute("INSERT INTO businesses (id, name, owner_user_id, main_store_id, billing_mode, catalog_mode, "
                    + "max_branches, created_at, updated_at) VALUES (1, 'Negocio', 1, 10, 'SHARED_TAX_ID', 'SHARED', 3, NOW(), NOW())");
            st.execute("UPDATE stores SET business_id = 1 WHERE id IN (10, 11)");
            config(st, 10, "ACTIVE", "2026-03-01 08:00:00");
            config(st, 11, "ACTIVE", "2026-01-05 09:30:00");
            config(st, 20, "SUSPENDED", "2026-02-10 10:00:00");
            config(st, 30, "IN_SETUP", "2026-04-01 10:00:00");
            invoice(st, 1, 10, "VALIDATED", "PRODUCTION", "'2026-05-02 12:00:00'", "2026-05-01 12:00:00");
            invoice(st, 2, 10, "PENDING", "PRODUCTION", "NULL", "2026-05-03 12:00:00");
            invoice(st, 3, 10, "ERROR", "PRODUCTION", "NULL", "2026-05-04 12:00:00");
            invoice(st, 4, 10, "REJECTED", "PRODUCTION", "NULL", "2026-05-05 12:00:00");
            invoice(st, 5, 10, "VALIDATED", "SANDBOX", "'2026-05-06 12:00:00'", "2026-05-06 12:00:00");
            invoice(st, 6, 10, "ERROR", "PRODUCTION", "NULL", "2026-05-07 12:00:00");
            st.execute("UPDATE electronic_invoices SET provider_document_id = 'doc-6' WHERE sale_id = 6");
        }

        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("75").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            assertEquals(LocalDateTime.of(2026, 5, 2, 12, 0), countedAt(st, 1), "issued: counts from its validation");
            assertEquals(LocalDateTime.of(2026, 5, 3, 12, 0), countedAt(st, 2), "waiting: counts from its creation");
            assertNull(countedAt(st, 3), "a failed invoice never took a document");
            assertNull(countedAt(st, 4), "a rejected invoice does not count");
            assertNull(countedAt(st, 5), "sandbox invoices do not count");
            assertEquals(LocalDateTime.of(2026, 5, 7, 12, 0), countedAt(st, 6),
                    "a failed invoice the provider already holds counts: its retry reconciles it without recounting");

            assertEquals(LocalDateTime.of(2026, 1, 5, 9, 30), anchorOf(st, 10), "the business pool starts at its earliest setup");
            assertEquals(LocalDateTime.of(2026, 2, 10, 10, 0), anchorOf(st, 20));
            assertNull(anchorOf(st, 11), "a branch has no pool of its own");
            assertNull(anchorOf(st, 30), "invoicing that was never active has no quota year yet");

            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            assertThrows(SQLException.class, () -> st.execute("INSERT INTO billing_document_quota_grants "
                    + "(plan_store_id, period_start, documents, reason, granted_by, created_at) "
                    + "VALUES (10, NOW(), 0, 'x', 'admin', NOW())"), "a grant gives at least one document");
        }
    }

    private static void config(Statement st, int storeId, String status, String createdAt) throws SQLException {
        st.execute("INSERT INTO store_billing_config (store_id, status, environment, created_at, updated_at) VALUES ("
                + storeId + ", '" + status + "', 'PRODUCTION', '" + createdAt + "', NOW())");
    }

    private static void invoice(Statement st, int saleId, int storeId, String status, String environment,
                                String validatedAt, String createdAt) throws SQLException {
        st.execute("INSERT INTO electronic_invoices (store_id, sale_id, status, environment, validated_at, attempts, "
                + "created_at, updated_at) VALUES (" + storeId + ", " + saleId + ", '" + status + "', '" + environment
                + "', " + validatedAt + ", 1, '" + createdAt + "', NOW())");
    }

    private static LocalDateTime countedAt(Statement st, int saleId) throws SQLException {
        try (ResultSet row = st.executeQuery("SELECT quota_counted_at FROM electronic_invoices WHERE sale_id = " + saleId)) {
            assertTrue(row.next());
            Timestamp value = row.getTimestamp(1);
            return value == null ? null : value.toLocalDateTime();
        }
    }

    private static LocalDateTime anchorOf(Statement st, int planStoreId) throws SQLException {
        try (ResultSet row = st.executeQuery("SELECT period_anchor FROM billing_document_quota WHERE plan_store_id = "
                + planStoreId)) {
            return row.next() ? row.getTimestamp(1).toLocalDateTime() : null;
        }
    }
}
