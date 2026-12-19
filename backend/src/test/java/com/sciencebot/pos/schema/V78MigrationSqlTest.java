package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V78 adds the revenue-tracking mark: a new column whose default leaves every existing product unmarked. */
class V78MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v78_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void addsTheTrackRevenueColumnWithADefaultThatLeavesEveryProductUnmarked() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("78").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", "");
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT IS_NULLABLE, COLUMN_DEFAULT FROM INFORMATION_SCHEMA.COLUMNS "
                     + "WHERE TABLE_NAME = 'PRODUCTS' AND COLUMN_NAME = 'TRACK_REVENUE'")) {
            assertTrue(rs.next(), "products.track_revenue exists");
            assertEquals("NO", rs.getString(1));
            assertEquals("FALSE", rs.getString(2).toUpperCase());
        }
    }
}
