package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * H2 rewrites {@code col = 'a' OR col = 'b'} into {@code IN (...)}, which it cannot validate from a connection other
 * than the one that created it: until a restart no sale could be saved on the dev database. V68 writes the same rule
 * in a form that is kept as is.
 */
class V68MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v68_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void salesAreCheckedFromAConnectionOtherThanTheMigrationOne() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            String sale = "INSERT INTO sales (invoice_number, customer_id, total_amount, cash_received, cash_change, "
                    + "user_id, store_id, payment_method, created_at) VALUES ('%s', 1, 10, %d, 0, 1, 1, '%s', NOW())";

            assertDoesNotThrow(() -> st.executeUpdate(sale.formatted("A", 10, "CASH")));
            assertDoesNotThrow(() -> st.executeUpdate(sale.formatted("B", 0, "CREDIT")));
            assertDoesNotThrow(() -> st.executeUpdate(sale.formatted("C", 4, "MIXED")));
            assertThrows(SQLException.class, () -> st.executeUpdate(sale.formatted("D", 4, "CASH")));
        }
    }
}
