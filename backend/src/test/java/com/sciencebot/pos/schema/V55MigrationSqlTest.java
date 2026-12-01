package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V55 adds the per-store activation of invoice reading: stores that already had settings stay without it. */
class V55MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v55_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String target) {
        return Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    @Test
    void existingSettingsKeepTheirCostRuleAndStartWithoutReading() throws Exception {
        flyway("54").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO purchase_import_settings(store_id, cost_includes_tax) VALUES (9, FALSE)");
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }

        flyway("55").migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery(
                        "SELECT cost_includes_tax, reading_enabled FROM purchase_import_settings WHERE store_id = 9")) {
            assertTrue(rs.next());
            assertFalse(rs.getBoolean(1));
            assertFalse(rs.getBoolean(2));
        }
    }
}
