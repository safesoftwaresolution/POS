package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V58 adds product presentations: old lines become base-unit lines (units = quantity) and nothing else changes. */
class V58MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v58_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String target) {
        return Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    private static String presentation(long storeId, String barcode) {
        String code = barcode == null ? "NULL" : "'" + barcode + "'";
        return "INSERT INTO product_presentations(store_id, product_id, name, units_per_presentation, sale_price, barcode, created_at, updated_at)"
                + " VALUES (" + storeId + ", 1, 'Paquete x20', 20, 100, " + code + ", CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)";
    }

    @Test
    void existingSaleAndReturnLinesBecomeBaseUnitLines() throws Exception {
        flyway("57").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO sale_items(sale_id, product_id, quantity, unit_price, subtotal) VALUES (1, 1, 3, 10, 30)");
            st.execute("INSERT INTO sale_return_items(sale_return_id, sale_item_id, product_id, quantity, unit_price, subtotal)"
                    + " VALUES (1, 1, 1, 2, 10, 20)");
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }

        flyway("58").migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT quantity, units, presentation_id, presentation_name FROM sale_items")) {
                assertTrue(rs.next());
                assertEquals(3, rs.getInt("quantity"));
                assertEquals(3, rs.getInt("units"));
                rs.getLong("presentation_id");
                assertTrue(rs.wasNull());
                assertNull(rs.getString("presentation_name"));
            }
            try (ResultSet rs = st.executeQuery("SELECT units FROM sale_return_items")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
        }
    }

    @Test
    void aBarcodeIsUniquePerStoreButPresentationsWithoutBarcodeDoNotCollide() throws Exception {
        flyway("58").migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute(presentation(1, "7701"));
            st.execute(presentation(2, "7701")); // another store may reuse it
            st.execute(presentation(1, null));
            st.execute(presentation(1, null));

            assertThrows(SQLException.class, () -> st.execute(presentation(1, "7701")));
            st.execute("SET REFERENTIAL_INTEGRITY TRUE");
        }
    }
}
