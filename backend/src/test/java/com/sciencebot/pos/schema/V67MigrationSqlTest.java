package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/** V67 lets the branches of a business share the contact email, so the column is no longer unique on its own. */
class V67MigrationSqlTest {

    @Test
    void twoStoresCanHaveTheSameEmail() throws Exception {
        String url = "jdbc:h2:mem:v67_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection conn = DriverManager.getConnection(url, "sa", ""); Statement st = conn.createStatement()) {
            // H2 2.4 fails to validate CHECK ... IN from a second connection; the check is not under test here.
            st.execute("ALTER TABLE stores DROP CONSTRAINT CK_stores_status");
            String insert = "INSERT INTO stores (name, email, status, email_verified, created_at, updated_at) "
                    + "VALUES ('%s', 'owner@x.co', 'ACTIVE', FALSE, NOW(), NOW())";
            st.executeUpdate(insert.formatted("Main"));
            assertDoesNotThrow(() -> st.executeUpdate(insert.formatted("Branch")));
        }
    }
}
