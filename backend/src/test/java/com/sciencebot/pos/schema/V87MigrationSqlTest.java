package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V87 adds how a plan request is paid; the requests that already exist keep going through support. */
class V87MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v87_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void addsThePaymentChannel_leavingExistingRequestsWithSupport() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("86").load().migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            // H2 2.4.x fails validating a CHECK ... IN (...) from a connection other than the one that created it.
            st.executeUpdate("ALTER TABLE stores DROP CONSTRAINT IF EXISTS CK_stores_status");
            st.executeUpdate("INSERT INTO stores (name, email, tax_id, status, email_verified, plan_code, created_at, updated_at) "
                    + "VALUES ('S', 's@test.com', '900', 'ACTIVE', TRUE, 'BASIC', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
            st.executeUpdate("INSERT INTO plan_requests (store_id, plan_code, billing_cycle, amount, status, created_at) "
                    + "SELECT MAX(id), 'BASIC', 'MONTHLY', 100, 'PENDING', CURRENT_TIMESTAMP FROM stores");
        }

        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("87").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT payment_channel FROM plan_requests")) {
            assertTrue(rs.next());
            assertEquals("SUPPORT", rs.getString(1));
        }
    }
}
