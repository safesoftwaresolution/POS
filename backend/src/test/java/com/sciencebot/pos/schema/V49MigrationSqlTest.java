package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertThrows;

/** V49 adds the memory of which product each supplier invoice line refers to. It only creates a table. */
class V49MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v49_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void aStoreRemembersOneProductPerSupplierLine_withAtLeastOneUnit() throws Exception {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target("49").load().migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            // Foreign keys are not what this test is about.
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute(insert(1, 2, "arroz diana", 24));

            assertThrows(SQLException.class, () -> st.execute(insert(1, 2, "arroz diana", 1)));
            assertThrows(SQLException.class, () -> st.execute(insert(1, 2, "panela", 0)));
            st.execute(insert(1, 3, "arroz diana", 1));
            st.execute(insert(4, 2, "arroz diana", 1));
        }
    }

    private static String insert(int store, int supplier, String key, int units) {
        return "INSERT INTO purchase_line_aliases (store_id, supplier_id, description_key, product_id, "
                + "units_per_package, updated_at) VALUES (" + store + ", " + supplier + ", '" + key + "', 9, "
                + units + ", CURRENT_TIMESTAMP)";
    }
}
