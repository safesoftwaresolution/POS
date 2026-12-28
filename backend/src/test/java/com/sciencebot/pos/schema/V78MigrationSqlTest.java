package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V78 stamps who took each part of a split sale and when: parts that already exist inherit the sale's seller and time. */
class V78MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v78_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void existingPartsInheritTheSellerAndTimeOfTheirSaleAndNewOnesCannotOmitThem() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("77").load().migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO sales (id, store_id, invoice_number, customer_id, total_amount, cash_received, cash_change, "
                    + "payment_method, user_id, created_at) VALUES (501, 1, 'FACT-501', 1, 16700, 8000, 0, 'MIXED', 42, "
                    + "TIMESTAMP '2026-12-01 10:30:00')");
            st.execute("INSERT INTO sale_payments (sale_id, payment_method, amount) VALUES (501, 'CASH', 8000)");
            st.execute("INSERT INTO sale_payments (sale_id, payment_method, amount) VALUES (501, 'NEQUI', 8700)");
        }

        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT created_by, created_at FROM sale_payments WHERE sale_id = 501")) {
            int parts = 0;
            while (rs.next()) {
                parts++;
                assertEquals(42L, rs.getLong(1));
                assertEquals("2026-12-01 10:30:00.0", rs.getTimestamp(2).toString());
            }
            assertEquals(2, parts);
        }
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = 'SALE_PAYMENTS' "
                     + "AND COLUMN_NAME IN ('CREATED_AT', 'CREATED_BY') AND IS_NULLABLE = 'NO'")) {
            assertTrue(rs.next());
            assertEquals(2, rs.getInt(1));
        }
    }
}
