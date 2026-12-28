package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the whole Flyway chain and checks that identifiers are unique per store, not across the platform. */
class V61MigrationSqlTest {

    @Test
    void twoStoresCanRepeatTheSameIdentifiers_oneStoreCannot() throws Exception {
        String url = "jdbc:h2:mem:v61_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").load().migrate();

        try (Connection conn = DriverManager.getConnection(url, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            String[] inserts = {
                    "INSERT INTO customers (full_name, identification, store_id, created_at, updated_at) "
                            + "VALUES ('Cliente General', '9999999999', %d, NOW(), NOW())",
                    "INSERT INTO suppliers (company_name, tax_id, store_id, created_at, updated_at) "
                            + "VALUES ('Proveedor', '900', %d, NOW(), NOW())",
                    "INSERT INTO products (name, internal_code, barcode, purchase_price, sale_price, category_id, "
                            + "store_id, created_at, updated_at) VALUES ('P', 'C1', '770', 1, 2, 1, %d, NOW(), NOW())",
            };
            for (String insert : inserts) {
                st.executeUpdate(insert.formatted(101));
                assertDoesNotThrow(() -> st.executeUpdate(insert.formatted(102)), insert);
                assertThrows(SQLException.class, () -> st.executeUpdate(insert.formatted(101)), insert);
            }
        }
    }
}
