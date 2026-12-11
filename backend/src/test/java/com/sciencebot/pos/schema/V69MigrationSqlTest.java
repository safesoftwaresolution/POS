package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/** The user email is optional: several accounts of the same platform can have none. */
class V69MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v69_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void severalUsersCanBeSavedWithoutEmail() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            String user = "INSERT INTO users (username, full_name, password, role, active, store_id, email, created_at, updated_at) "
                    + "VALUES ('%s', 'Seller', 'x', 'SELLER', TRUE, 1, NULL, NOW(), NOW())";

            assertDoesNotThrow(() -> st.executeUpdate(user.formatted("first")));
            assertDoesNotThrow(() -> st.executeUpdate(user.formatted("second")));
        }
    }
}
