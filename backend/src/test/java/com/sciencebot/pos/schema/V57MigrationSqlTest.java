package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V57 adds cash sessions: one open session per user, and old rows stay without a session. */
class V57MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v57_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String target) {
        return Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    private static String insertSession(long userId, String status, String openUserId) {
        return "INSERT INTO cash_sessions(store_id, user_id, status, open_user_id, opening_float, opened_at, last_activity_at)"
                + " VALUES (1, " + userId + ", '" + status + "', " + openUserId + ", 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)";
    }

    @Test
    void existingRowsKeepNoSessionAndStoresStartWithoutTheRequirement() throws Exception {
        flyway("56").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO sales(store_id, customer_id, user_id, total_amount, cash_received, cash_change, invoice_number, created_at)"
                    + " VALUES (7, 1, 1, 10, 10, 0, 'FACT-OLD', CURRENT_TIMESTAMP)");
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }

        flyway("57").migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT cash_session_id FROM sales WHERE invoice_number = 'FACT-OLD'")) {
            assertTrue(rs.next());
            rs.getLong(1);
            assertTrue(rs.wasNull());
        }
    }

    @Test
    void aUserCannotHaveTwoOpenSessionsButCanHaveManyClosedOnesAndOthersCanOpenTheirOwn() throws Exception {
        flyway("57").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute(insertSession(10, "OPEN", "10"));
            // another seller of the same store opens their own at the same time
            st.execute(insertSession(11, "OPEN", "11"));
            // closed sessions of the same user do not collide (open_user_id is null once closed)
            st.execute(insertSession(10, "CLOSED", "NULL"));
            st.execute(insertSession(10, "CLOSED", "NULL"));

            assertThrows(SQLException.class, () -> st.execute(insertSession(10, "OPEN", "10")));
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }
    }

    @Test
    void salesReturnsAndCreditMovementsCanPointToASession() throws Exception {
        flyway("57").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SELECT cash_session_id FROM sales WHERE 1 = 0");
            st.execute("SELECT cash_session_id, cash_refund FROM sale_returns WHERE 1 = 0");
            st.execute("SELECT cash_session_id FROM credit_movements WHERE 1 = 0");
        }
    }

    @Test
    void theRequirementDefaultsToOffAndTotalsAreStoredPerMethod() throws Exception {
        flyway("57").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO cash_register_settings(store_id, updated_at) VALUES (5, CURRENT_TIMESTAMP)");
            try (ResultSet rs = st.executeQuery("SELECT required FROM cash_register_settings WHERE store_id = 5")) {
                assertTrue(rs.next());
                assertFalse(rs.getBoolean(1));
            }
            st.execute(insertSession(20, "CLOSED", "NULL"));
            long sessionId;
            try (ResultSet rs = st.executeQuery("SELECT MAX(id) FROM cash_sessions")) {
                rs.next();
                sessionId = rs.getLong(1);
            }
            st.execute("INSERT INTO cash_session_totals(session_id, payment_method, amount) VALUES (" + sessionId + ", 'CASH', 100)");
            assertThrows(SQLException.class, () -> st.execute(
                    "INSERT INTO cash_session_totals(session_id, payment_method, amount) VALUES (" + sessionId + ", 'CASH', 5)"));
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }
    }

    @Test
    void closeColumnsStartEmpty() throws Exception {
        flyway("57").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute(insertSession(30, "OPEN", "30"));
            try (ResultSet rs = st.executeQuery(
                    "SELECT expected_cash, counted_cash, difference, closed_at FROM cash_sessions WHERE user_id = 30")) {
                assertTrue(rs.next());
                assertNull(rs.getBigDecimal(1));
                assertNull(rs.getBigDecimal(2));
                assertNull(rs.getBigDecimal(3));
                assertNull(rs.getTimestamp(4));
            }
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }
    }
}
