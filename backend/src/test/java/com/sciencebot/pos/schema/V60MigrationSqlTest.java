package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V60 lets a store hide the point of sale: every existing store keeps it. */
class V60MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v60_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String target) {
        return Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    @Test
    void existingStoresKeepThePointOfSale() throws Exception {
        flyway("60").migrate();

        // The stores created by earlier migrations are the existing rows; inserting more here trips the H2 CHECK bug.
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*), COUNT(CASE WHEN uses_pos THEN 1 END) FROM stores")) {
            assertTrue(rs.next());
            assertTrue(rs.getInt(1) > 0);
            assertEquals(rs.getInt(1), rs.getInt(2));
        }
    }
}
