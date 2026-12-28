package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V79 turns every withdrawal already taken from a drawer into one linked finance expense; money put in is left alone. */
class V79MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v79_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void everyExistingWithdrawalBecomesOneLinkedExpenseAndMoneyPutInIsLeftAlone() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("78").load().migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO users (id, username, full_name, password, role, store_id, created_at, updated_at) VALUES (42, 'ana', 'Ana', 'x', 'SELLER', 1, TIMESTAMP '2026-01-01 00:00:00', TIMESTAMP '2026-01-01 00:00:00')");
            st.execute("INSERT INTO cash_movements (id, store_id, session_id, user_id, type, amount, reason, created_at) "
                    + "VALUES (1, 1, 7, 42, 'OUT', 4000, 'Domicilio', TIMESTAMP '2026-12-01 10:30:00')");
            st.execute("INSERT INTO cash_movements (id, store_id, session_id, user_id, type, amount, reason, created_at) "
                    + "VALUES (2, 1, 7, 42, 'IN', 1000, 'Sencillo', TIMESTAMP '2026-12-01 11:00:00')");
        }

        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT store_id, type, category, description, amount, payment_method, movement_date, "
                     + "username, cash_movement_id FROM finance_movements")) {
            assertTrue(rs.next());
            assertEquals(1L, rs.getLong("store_id"));
            assertEquals("EXPENSE", rs.getString("type"));
            assertEquals("Salida de caja", rs.getString("category"));
            assertEquals("Domicilio", rs.getString("description"));
            assertEquals(0, rs.getBigDecimal("amount").compareTo(new java.math.BigDecimal("4000")));
            assertEquals("CASH", rs.getString("payment_method"));
            assertEquals("2026-12-01", rs.getDate("movement_date").toString());
            assertEquals("ana", rs.getString("username"));
            assertEquals(1L, rs.getLong("cash_movement_id"));
            assertFalse(rs.next());
        }
    }
}
