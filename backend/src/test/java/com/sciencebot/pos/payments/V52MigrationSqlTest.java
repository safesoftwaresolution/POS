package com.sciencebot.pos.payments;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V52 creates payment_attempts: unique reference and provider transaction id, FK to stores, both indexes. */
class V52MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v52_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static void insertStore(Statement st) throws Exception {
        st.executeUpdate("INSERT INTO stores (name, email, tax_id, status, email_verified, plan_code, created_at, updated_at) "
                + "VALUES ('S', 's@test.com', '900', 'ACTIVE', TRUE, 'BASIC', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private static String attempt(String reference, String txId, long storeId) {
        return "INSERT INTO payment_attempts (reference, purpose, purpose_id, store_id, amount_in_cents, currency, "
                + "environment, status, provider_transaction_id, created_at, updated_at) VALUES ('" + reference
                + "', 'PLAN_REQUEST', 1, " + storeId + ", 100, 'COP', 'SANDBOX', 'PENDING', "
                + (txId == null ? "NULL" : "'" + txId + "'") + ", CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)";
    }

    @Test
    void createsTheTable_withUniquenessForeignKeyAndIndexes() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("52").load().migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            // H2 2.4.x fails validating a CHECK ... IN (...) from a connection other than the one that created it.
            st.executeUpdate("ALTER TABLE stores DROP CONSTRAINT IF EXISTS CK_stores_status");
            insertStore(st);
            long storeId;
            try (ResultSet rs = st.executeQuery("SELECT MAX(id) FROM stores")) {
                assertTrue(rs.next());
                storeId = rs.getLong(1);
            }

            st.executeUpdate(attempt("PLAN-1-A", "TX-1", storeId));
            st.executeUpdate(attempt("PLAN-1-B", null, storeId));
            st.executeUpdate(attempt("PLAN-1-C", null, storeId)); // many attempts without a transaction id are fine

            assertThrows(SQLException.class, () -> st.executeUpdate(attempt("PLAN-1-A", null, storeId)),
                    "reference is unique");
            assertThrows(SQLException.class, () -> st.executeUpdate(attempt("PLAN-1-D", "TX-1", storeId)),
                    "provider_transaction_id is unique");
            assertThrows(SQLException.class, () -> st.executeUpdate(attempt("PLAN-1-E", null, storeId + 999)),
                    "store_id references stores");

            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM payment_attempts")) {
                assertTrue(rs.next());
                assertEquals(3L, rs.getLong(1));
            }
            Set<String> indexes = new HashSet<>();
            try (ResultSet rs = st.executeQuery("SELECT INDEX_NAME FROM INFORMATION_SCHEMA.INDEXES "
                    + "WHERE TABLE_NAME = 'PAYMENT_ATTEMPTS'")) {
                while (rs.next()) {
                    indexes.add(rs.getString(1).toUpperCase());
                }
            }
            assertTrue(indexes.contains("IDX_PAYMENT_ATTEMPTS_PURPOSE"), indexes.toString());
            assertTrue(indexes.contains("IDX_PAYMENT_ATTEMPTS_STATUS_UPDATED"), indexes.toString());
        }
    }
}
