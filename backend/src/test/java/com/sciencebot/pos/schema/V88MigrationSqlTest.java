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

/** V88 adds the pins of each user: one per product, removed together with the product. */
class V88MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v88_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void createsThePins_uniquePerUserAndProduct_andCascadesWithTheProduct() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("88").load().migrate();
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.executeUpdate("INSERT INTO user_product_pins (user_id, product_id) VALUES (1, 1)");
            assertThrows(SQLException.class,
                    () -> st.executeUpdate("INSERT INTO user_product_pins (user_id, product_id) VALUES (1, 1)"));
            try (ResultSet rs = st.executeQuery("SELECT DELETE_RULE FROM INFORMATION_SCHEMA.REFERENTIAL_CONSTRAINTS "
                    + "WHERE UPPER(CONSTRAINT_NAME) LIKE 'FK_USER_PRODUCT_PINS_%'")) {
                int cascades = 0;
                while (rs.next()) {
                    assertEquals("CASCADE", rs.getString(1));
                    cascades++;
                }
                assertTrue(cascades == 2);
            }
        }
    }
}
