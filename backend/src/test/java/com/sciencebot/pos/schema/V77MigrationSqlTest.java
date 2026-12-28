package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V77 adds products sold by weight: only new columns whose defaults leave every existing row sold by unit. */
class V77MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v77_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void addsTheWeightColumnsWithDefaultsThatKeepEveryRowSoldByUnit() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("77").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", "")) {
            for (String table : new String[] {"PRODUCTS", "SALE_ITEMS", "PURCHASE_ITEMS"}) {
                try (PreparedStatement ps = conn.prepareStatement("SELECT IS_NULLABLE, COLUMN_DEFAULT FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_NAME = ? AND COLUMN_NAME = 'SOLD_BY_WEIGHT'")) {
                    ps.setString(1, table);
                    try (ResultSet rs = ps.executeQuery()) {
                        assertTrue(rs.next(), table + ".sold_by_weight exists");
                        assertEquals("NO", rs.getString(1), table);
                        assertEquals("FALSE", rs.getString(2).toUpperCase(), table);
                    }
                }
            }
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT IS_NULLABLE, CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS "
                         + "WHERE TABLE_NAME = 'PRODUCTS' AND COLUMN_NAME = 'SCALE_PLU'")) {
                assertTrue(rs.next());
                assertEquals("YES", rs.getString(1));
                assertEquals(6, rs.getInt(2));
            }
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT CONSTRAINT_TYPE FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS "
                         + "WHERE TABLE_NAME = 'PRODUCTS' AND CONSTRAINT_NAME = 'UK_PRODUCTS_STORE_SCALE_PLU'")) {
                assertTrue(rs.next(), "the scale code is unique per store");
                assertEquals("UNIQUE", rs.getString(1));
            }
        }
    }
}
