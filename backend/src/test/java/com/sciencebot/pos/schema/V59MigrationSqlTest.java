package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V59 lets a purchase line carry a presentation: old lines become base-unit lines (units = quantity). */
class V59MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v59_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String target) {
        return Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    @Test
    void existingPurchaseLinesBecomeBaseUnitLines() throws Exception {
        flyway("58").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO purchase_items(purchase_id, product_id, quantity, unit_cost, subtotal) VALUES (1, 1, 12, 5, 60)");
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }

        flyway("59").migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT quantity, units, presentation_id, presentation_name FROM purchase_items")) {
            assertTrue(rs.next());
            assertEquals(12, rs.getInt("quantity"));
            assertEquals(12, rs.getInt("units"));
            rs.getLong("presentation_id");
            assertTrue(rs.wasNull());
            assertNull(rs.getString("presentation_name"));
        }
    }
}
