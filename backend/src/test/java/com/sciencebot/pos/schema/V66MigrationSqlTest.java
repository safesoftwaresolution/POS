package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the whole Flyway chain: the sale payment CHECK lets a split sale keep only its cash part. */
class V66MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v66_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void salePaymentCheckExemptsSplitSalesAndKeepsTheCashRule() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", "");
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT cc.CHECK_CLAUSE FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc "
                     + "WHERE cc.CONSTRAINT_NAME = 'CK_SALE_PAYMENT'")) {
            assertTrue(rs.next(), "the payment CHECK must still exist");
            String clause = rs.getString(1).toUpperCase();
            assertTrue(clause.contains("MIXED") && clause.contains("CREDIT"), clause);
            assertTrue(clause.contains("CASH_RECEIVED"), clause);
        }
    }
}
