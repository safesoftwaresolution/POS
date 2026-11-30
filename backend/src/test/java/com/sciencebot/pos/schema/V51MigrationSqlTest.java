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

/** V51 lets a KYC document live in private storage: a key and no public URL. Existing rows are untouched. */
class V51MigrationSqlTest {

    private static final String URL = "jdbc:h2:mem:v51_migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    @Test
    void existingUrlsAreKept_andNewRowsNeedOnlyAPrivateKey() throws Exception {
        migrateTo("50");
        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            // Foreign keys are not what this test is about.
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            // H2 2.4 cannot validate CHECK ... IN from a connection other than the one that created it.
            st.execute("ALTER TABLE store_documents DROP CONSTRAINT CK_store_docs_status");
            st.execute("ALTER TABLE store_documents DROP CONSTRAINT CK_store_docs_type");
            st.execute("INSERT INTO store_documents (store_id, document_type, document_url, status, uploaded_at) "
                    + "VALUES (1, 'RUT', 'https://cdn.test/documentos/a.pdf', 'PENDING', CURRENT_TIMESTAMP)");
        }

        migrateTo("51");

        try (Connection conn = DriverManager.getConnection(URL, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute("INSERT INTO store_documents (store_id, document_type, document_key, status, uploaded_at) "
                    + "VALUES (2, 'RUT', 'private/documentos/tienda-2/b.pdf', 'PENDING', CURRENT_TIMESTAMP)");
            try (ResultSet rows = st.executeQuery(
                    "SELECT document_url, document_key FROM store_documents ORDER BY store_id")) {
                assertTrue(rows.next());
                assertEquals("https://cdn.test/documentos/a.pdf", rows.getString(1));
                assertNull(rows.getString(2));
                assertTrue(rows.next());
                assertNull(rows.getString(1));
            }
        }
    }

    /** The H2 dev database must keep accepting writes once Flyway's connection is closed, and keep its checks. */
    @Test
    void afterMigrating_anotherConnectionCanWriteAndInvalidValuesAreStillRejected() throws Exception {
        String url = "jdbc:h2:mem:v51_checks_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").target("51").load().migrate();

        try (Connection conn = DriverManager.getConnection(url, "sa", ""); Statement st = conn.createStatement()) {
            st.execute("SET REFERENTIAL_INTEGRITY FALSE");
            st.execute(insert("RUT", "PENDING"));
            assertThrows(SQLException.class, () -> st.execute(insert("RUT", "UNKNOWN")));
            assertThrows(SQLException.class, () -> st.execute(insert("PASSPORT", "PENDING")));
        }
    }

    private static String insert(String type, String status) {
        return "INSERT INTO store_documents (store_id, document_type, document_key, status, uploaded_at) VALUES "
                + "(1, '" + type + "', 'private/documentos/tienda-1/a.pdf', '" + status + "', CURRENT_TIMESTAMP)";
    }

    private static void migrateTo(String version) {
        Flyway.configure().dataSource(URL, "sa", "").locations("classpath:db/migration").target(version).load().migrate();
    }
}
