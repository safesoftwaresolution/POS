package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

/** Users that existed before V62 keep working, with an empty document. */
class V62MigrationSqlTest {

    @Test
    void existingUsersGetANullDocument() throws Exception {
        String url = "jdbc:h2:mem:v62_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").target("61").load().migrate();

        try (Connection conn = DriverManager.getConnection(url, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.executeUpdate("INSERT INTO users (username, password, role, full_name, email, created_at, updated_at) "
                    + "VALUES ('viejo', 'x', 'SELLER', 'Viejo', 'viejo@test.local', NOW(), NOW())");

            Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").load().migrate();

            try (ResultSet rs = st.executeQuery(
                    "SELECT document_type, document_number FROM users WHERE username = 'viejo'")) {
                assertTrue(rs.next());
                assertNull(rs.getString(1));
                assertNull(rs.getString(2));
            }
        }
    }
}
