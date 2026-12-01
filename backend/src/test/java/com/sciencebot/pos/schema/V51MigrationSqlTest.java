package com.sciencebot.pos.schema;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V51 turns the plan table into the 4-plan commercial catalog: names, documents, billing flag and extra packs. */
class V51MigrationSqlTest {

    private static final String DATA_URL = "jdbc:h2:mem:v51_data_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
    private static final String SCHEMA_URL = "jdbc:h2:mem:v51_schema_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private static Flyway flyway(String url, String target) {
        return Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").target(target).load();
    }

    private static long count(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }

    private static void insertStore(Statement st, String name, String planCode) throws Exception {
        st.executeUpdate("INSERT INTO stores (name, email, tax_id, status, email_verified, plan_code, created_at, updated_at) "
                + "VALUES ('" + name + "', '" + name + "@test.com', '900', 'ACTIVE', TRUE, '" + planCode + "', "
                + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private record PlanRow(String code, String name, int users, int sortOrder, BigDecimal monthly, BigDecimal yearly,
                           Integer documents, boolean billing) {}

    private static List<PlanRow> plans(Statement st) throws Exception {
        List<PlanRow> rows = new ArrayList<>();
        try (ResultSet rs = st.executeQuery("SELECT code, name, max_additional_users, sort_order, monthly_price, "
                + "yearly_price, included_documents_per_year, billing_included FROM plans ORDER BY sort_order")) {
            while (rs.next()) {
                Object docs = rs.getObject("included_documents_per_year");
                rows.add(new PlanRow(rs.getString("code"), rs.getString("name"), rs.getInt("max_additional_users"),
                        rs.getInt("sort_order"), rs.getBigDecimal("monthly_price"), rs.getBigDecimal("yearly_price"),
                        docs == null ? null : ((Number) docs).intValue(), rs.getBoolean("billing_included")));
            }
        }
        return rows;
    }

    private static List<String> packs(Statement st, String planCode) throws Exception {
        List<String> rows = new ArrayList<>();
        try (ResultSet rs = st.executeQuery("SELECT documents, price FROM plan_extra_packs WHERE plan_code = '"
                + planCode + "' ORDER BY documents")) {
            while (rs.next()) {
                rows.add(rs.getInt("documents") + "x" + rs.getBigDecimal("price").toPlainString());
            }
        }
        return rows;
    }

    @Test
    void catalogGetsTheFourCommercialPlans_pricesOnlyWhereNull_andStoresAndLimitsUntouched() throws Exception {
        flyway(DATA_URL, "50").migrate();
        try (Connection conn = DriverManager.getConnection(DATA_URL, "sa", ""); Statement st = conn.createStatement()) {
            // H2 2.4.x fails validating a CHECK ... IN (...) from a connection other than the one that created it.
            st.executeUpdate("ALTER TABLE stores DROP CONSTRAINT IF EXISTS CK_stores_status");
            // The SUPER_ADMIN already loaded a price for STANDARD and a yearly one for BASIC: neither may be overwritten.
            st.executeUpdate("UPDATE plans SET monthly_price = 70000.00 WHERE code = 'STANDARD'");
            st.executeUpdate("UPDATE plans SET yearly_price = 400000.00 WHERE code = 'BASIC'");
            insertStore(st, "onbasic", "BASIC");
            insertStore(st, "onstandard", "STANDARD");
            insertStore(st, "onpro", "PRO");
            long storesBefore = count(st, "SELECT COUNT(*) FROM stores");

            flyway(DATA_URL, "51").migrate();

            List<PlanRow> plans = plans(st);
            assertEquals(List.of(
                    new PlanRow("BASIC", "Emprendedor", 1, 1, new BigDecimal("39900.00"), new BigDecimal("400000.00"), null, false),
                    new PlanRow("STANDARD", "Negocio", 4, 2, new BigDecimal("70000.00"), null, 300, true),
                    new PlanRow("PRO", "Profesional", 10, 3, new BigDecimal("89900.00"), null, 1500, true),
                    new PlanRow("ENTERPRISE", "Empresa", 20, 4, new BigDecimal("129900.00"), null, 5000, true)), plans);

            assertEquals(List.of("60x26000.00", "140x60000.00"), packs(st, "STANDARD"));
            assertEquals(List.of("60x26000.00", "140x60000.00"), packs(st, "PRO"));
            assertEquals(List.of(), packs(st, "BASIC"));
            assertEquals(List.of(), packs(st, "ENTERPRISE"));
            assertEquals(4, count(st, "SELECT COUNT(*) FROM plan_extra_packs"));

            assertEquals(storesBefore, count(st, "SELECT COUNT(*) FROM stores"));
            assertEquals(1, count(st, "SELECT COUNT(*) FROM stores WHERE email = 'onbasic@test.com' AND plan_code = 'BASIC'"));
            assertEquals(1, count(st, "SELECT COUNT(*) FROM stores WHERE email = 'onstandard@test.com' AND plan_code = 'STANDARD'"));
            assertEquals(1, count(st, "SELECT COUNT(*) FROM stores WHERE email = 'onpro@test.com' AND plan_code = 'PRO'"));
        }
    }

    @Test
    void freshCatalogWithoutPricesGetsTheImagePrices_andNoYearlyPrice() throws Exception {
        String url = "jdbc:h2:mem:v51_null_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        flyway(url, "50").migrate();
        try (Connection conn = DriverManager.getConnection(url, "sa", ""); Statement st = conn.createStatement()) {
            flyway(url, "51").migrate();

            List<PlanRow> plans = plans(st);
            assertEquals(List.of("39900.00", "59900.00", "89900.00", "129900.00"),
                    plans.stream().map(p -> p.monthly().toPlainString()).toList());
            assertTrue(plans.stream().allMatch(p -> p.yearly() == null));
        }
    }

    @Test
    void newColumnsAndPackTable_haveTheMigratedShapeAndKeys() throws Exception {
        flyway(SCHEMA_URL, "51").migrate();
        try (Connection conn = DriverManager.getConnection(SCHEMA_URL, "sa", ""); Statement st = conn.createStatement()) {
            assertColumn(st, "PLANS", "INCLUDED_DOCUMENTS_PER_YEAR", "INTEGER", "YES");
            assertColumn(st, "PLANS", "BILLING_INCLUDED", "BOOLEAN", "NO");
            assertColumn(st, "PLAN_EXTRA_PACKS", "ID", "BIGINT", "NO");
            assertColumn(st, "PLAN_EXTRA_PACKS", "PLAN_CODE", "CHARACTER VARYING", "NO");
            assertColumn(st, "PLAN_EXTRA_PACKS", "DOCUMENTS", "INTEGER", "NO");
            assertColumn(st, "PLAN_EXTRA_PACKS", "PRICE", "NUMERIC", "NO");
            try (ResultSet rs = st.executeQuery("SELECT NUMERIC_PRECISION, NUMERIC_SCALE FROM INFORMATION_SCHEMA.COLUMNS "
                    + "WHERE TABLE_NAME = 'PLAN_EXTRA_PACKS' AND COLUMN_NAME = 'PRICE'")) {
                assertTrue(rs.next());
                assertEquals(12, rs.getInt(1));
                assertEquals(2, rs.getInt(2));
            }

            // Same plan + same documents is refused; an unknown plan is refused; the same documents on another plan is fine.
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES ('PRO', 60, 1.00)"));
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES ('NOPE', 10, 1.00)"));
            st.executeUpdate("INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES ('BASIC', 60, 1.00)");
            assertFalse(packs(st, "BASIC").isEmpty());
        }
    }

    private static void assertColumn(Statement st, String table, String column, String type, String nullable) throws Exception {
        try (ResultSet rs = st.executeQuery("SELECT DATA_TYPE, IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_NAME = '" + table + "' AND COLUMN_NAME = '" + column + "'")) {
            assertTrue(rs.next(), table + "." + column + " exists");
            assertEquals(type, rs.getString("DATA_TYPE"), column);
            assertEquals(nullable, rs.getString("IS_NULLABLE"), column);
        }
    }

    @Test
    void billingIncludedDefaultsToFalse_andDocumentsToNull_forANewPlan() throws Exception {
        String url = "jdbc:h2:mem:v51_default_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        flyway(url, "51").migrate();
        try (Connection conn = DriverManager.getConnection(url, "sa", ""); Statement st = conn.createStatement()) {
            st.executeUpdate("INSERT INTO plans (code, name, max_additional_users, sort_order) VALUES ('X', 'X', 1, 9)");
            try (ResultSet rs = st.executeQuery("SELECT billing_included, included_documents_per_year FROM plans WHERE code = 'X'")) {
                assertTrue(rs.next());
                assertFalse(rs.getBoolean(1));
                assertNull(rs.getObject(2));
            }
        }
    }
}
