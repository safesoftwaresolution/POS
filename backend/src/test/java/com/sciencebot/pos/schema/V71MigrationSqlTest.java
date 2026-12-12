package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V71 lets a sale line be a combo: existing product and service lines keep their rule, and the CHECK is validated from
 * a connection other than Flyway's (H2 bug with IN, see V68).
 */
class V71MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v71_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String target) {
        return Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    private static String line(String type, String productId, String serviceId, String comboId) {
        return "INSERT INTO sale_items(sale_id, product_id, service_id, combo_id, item_type, quantity, unit_price, subtotal, units)"
                + " VALUES (1, " + productId + ", " + serviceId + ", " + comboId + ", '" + type + "', 1, 10, 10, 1)";
    }

    @Test
    void existingLinesStayAndAComboLineNeedsOnlyItsCombo() throws Exception {
        flyway("70").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO sale_items(sale_id, product_id, item_type, quantity, unit_price, subtotal, units)"
                    + " VALUES (1, 1, 'PRODUCT', 3, 10, 30, 3)");
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }

        flyway("71").migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT item_type, combo_id FROM sale_items")) {
                assertTrue(rs.next());
                assertEquals("PRODUCT", rs.getString("item_type"));
                rs.getLong("combo_id");
                assertTrue(rs.wasNull());
            }
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute(line("COMBO", "NULL", "NULL", "7"));
            st.execute(line("PRODUCT", "1", "NULL", "NULL"));
            st.execute(line("SERVICE", "NULL", "2", "NULL"));
            st.execute("INSERT INTO sale_item_components(sale_item_id, product_id, presentation_id, units) VALUES (1, 1, NULL, 2)");

            assertThrows(SQLException.class, () -> st.execute(line("COMBO", "NULL", "NULL", "NULL")));
            assertThrows(SQLException.class, () -> st.execute(line("COMBO", "1", "NULL", "7")));
            assertThrows(SQLException.class, () -> st.execute(line("PRODUCT", "1", "NULL", "7")));
            assertThrows(SQLException.class, () -> st.execute(line("SERVICE", "NULL", "2", "7")));
            assertThrows(SQLException.class, () -> st.execute(line("OTHER", "1", "NULL", "NULL")));
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }
    }
}
