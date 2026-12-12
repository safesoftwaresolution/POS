package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** V73 adds which stores may use the cashier assistant. A row starts off and each store has at most one. */
class V73MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v73_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void aStoreStartsWithTheAssistantOffAndHasOneRow() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("73").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            // Foreign keys are not what this test is about.
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO voice_assistant_stores (store_id) VALUES (5)");

            try (var row = st.executeQuery("SELECT enabled FROM voice_assistant_stores WHERE store_id = 5")) {
                row.next();
                assertFalse(row.getBoolean(1));
            }
            assertThrows(SQLException.class,
                    () -> st.execute("INSERT INTO voice_assistant_stores (store_id) VALUES (5)"));
        }
    }
}
