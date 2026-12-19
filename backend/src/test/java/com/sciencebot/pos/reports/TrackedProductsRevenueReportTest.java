package com.sciencebot.pos.reports;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.reports.internal.repositories.ReportDaoJdbc;
import com.sciencebot.pos.reports.internal.services.ReportServiceImpl;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the real SQL of /reports/tracked-products against the full Flyway schema on H2: only the products the
 * administrator marked, net of returns, without voided sales, other stores or sales outside the range.
 */
class TrackedProductsRevenueReportTest {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 10, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 10, 31, 23, 59, 59);

    private static JdbcClient jdbc;
    private static long storeA;
    private static long volador;
    private static long mango;
    private static long chicle;
    private static int invoice = 0;
    private static int code = 0;

    private final ReportServiceImpl service = new ReportServiceImpl(new ReportDaoJdbc(jdbc));

    @BeforeAll
    static void migrateAndSeed() {
        String url = "jdbc:h2:mem:tracked_products_report_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(new DriverManagerDataSource(url, "sa", ""));

        // H2 2.4.x fails validating a CHECK ... IN (...) from another connection (see CLAUDE.md).
        jdbc.sql("ALTER TABLE stores DROP CONSTRAINT IF EXISTS CK_stores_status").update();
        jdbc.sql("INSERT INTO categories (name, created_at, updated_at) VALUES ('Tracked test', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .update();
        long category = jdbc.sql("SELECT id FROM categories WHERE name = 'Tracked test'").query(Long.class).single();

        storeA = store("tracked-a@test.com");
        long storeB = store("tracked-b@test.com");
        long userA = user(storeA, "tracked-user-a");
        long userB = user(storeB, "tracked-user-b");
        long customerA = customer(storeA, "1");
        long customerB = customer(storeB, "2");

        volador = product(storeA, category, "Volador", true, false);
        mango = product(storeA, category, "Mango", true, true);       // sold by weight: grams
        chicle = product(storeA, category, "Chicle", true, false);    // marked, never sold
        long arroz = product(storeA, category, "Arroz", false, false); // sold but not marked
        long other = product(storeB, category, "Volador B", true, false);

        long s1 = sale(storeA, userA, customerA, "2026-10-10T10:00:00", false);
        long voladorLine = line(s1, volador, 2, 2, "2000", false);
        line(s1, mango, 1500, 1500, "4000", true);
        line(s1, arroz, 1, 1, "3000", false);
        long s2 = sale(storeA, userA, customerA, "2026-10-11T10:00:00", false);
        line(s2, volador, 1, 6, "5000", false);                        // a pack of 6: its own price
        long voided = sale(storeA, userA, customerA, "2026-10-12T10:00:00", true);
        line(voided, volador, 9, 9, "9999", false);
        long before = sale(storeA, userA, customerA, "2026-09-30T23:59:00", false);
        line(before, volador, 1, 1, "777", false);
        long sB = sale(storeB, userB, customerB, "2026-10-10T10:00:00", false);
        line(sB, other, 1, 1, "55555", false);

        returnOf(s1, storeA, userA, voladorLine, volador, 1, "1000");
    }

    @BeforeEach
    void tenant() {
        TenantContext.setStoreId(storeA);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void listsOnlyTheMarkedProductsOfTheStore_netOfReturns_sortedByNetAmount() {
        List<TrackedProductRevenueDto> rows = service.getTrackedProductsRevenue(FROM, TO);

        assertEquals(List.of(volador, mango, chicle), rows.stream().map(TrackedProductRevenueDto::productId).toList());

        TrackedProductRevenueDto v = rows.get(0);
        assertEquals("Volador", v.productName());
        assertEquals(7, v.quantitySold(), "2 + a pack of 6 - 1 returned");
        assertEquals(2, v.salesCount(), "the voided sale and the one before the range do not count");
        assertMoney("7000", v.grossAmount());
        assertMoney("1000", v.returnedAmount());
        assertMoney("6000", v.netAmount());
        assertFalse(v.soldByWeight());

        TrackedProductRevenueDto m = rows.get(1);
        assertTrue(m.soldByWeight());
        assertEquals(1500, m.quantitySold(), "grams");
        assertMoney("4000", m.netAmount());
    }

    @Test
    void aMarkedProductWithoutSales_comesOutInZero() {
        TrackedProductRevenueDto c = service.getTrackedProductsRevenue(FROM, TO).get(2);

        assertEquals("Chicle", c.productName());
        assertEquals(0, c.quantitySold());
        assertEquals(0, c.salesCount());
        assertMoney("0", c.grossAmount());
        assertMoney("0", c.returnedAmount());
        assertMoney("0", c.netAmount());
    }

    @Test
    void outsideTheRange_everyMarkedProductComesOutInZero() {
        List<TrackedProductRevenueDto> rows = service.getTrackedProductsRevenue(
                LocalDateTime.of(2026, 11, 1, 0, 0), LocalDateTime.of(2026, 11, 30, 23, 59));

        assertEquals(3, rows.size());
        assertTrue(rows.stream().allMatch(r -> r.netAmount().signum() == 0 && r.salesCount() == 0));
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    private static long store(String email) {
        jdbc.sql("INSERT INTO stores (name, email, tax_id, status, email_verified, created_at, updated_at) "
                + "VALUES (:e, :e, '900', 'ACTIVE', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)").param("e", email).update();
        return jdbc.sql("SELECT id FROM stores WHERE email = :e").param("e", email).query(Long.class).single();
    }

    private static long user(long storeId, String username) {
        jdbc.sql("INSERT INTO users (username, password, email, full_name, role, active, store_id, created_at, updated_at) "
                + "VALUES (:u, 'x', :u, :u, 'SELLER', TRUE, :s, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .param("u", username).param("s", storeId).update();
        return jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", username).query(Long.class).single();
    }

    private static long customer(long storeId, String identification) {
        jdbc.sql("INSERT INTO customers (full_name, identification, active, store_id, created_at, updated_at) "
                + "VALUES ('Cliente', :i || :s, TRUE, :s, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .param("i", identification).param("s", storeId).update();
        return jdbc.sql("SELECT id FROM customers WHERE store_id = :s").param("s", storeId).query(Long.class).single();
    }

    private static long product(long storeId, long categoryId, String name, boolean tracked, boolean weighed) {
        String internalCode = "TRK-" + (++code);
        jdbc.sql("INSERT INTO products (store_id, internal_code, name, category_id, purchase_price, sale_price, "
                        + "quantity_available, min_stock, active, tax_rate, sold_by_weight, track_revenue, created_at, updated_at) "
                        + "VALUES (:s, :c, :n, :cat, 1, 2, 100, 0, TRUE, 0, :w, :t, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .param("s", storeId).param("c", internalCode).param("n", name).param("cat", categoryId)
                .param("w", weighed).param("t", tracked).update();
        return jdbc.sql("SELECT id FROM products WHERE internal_code = :c").param("c", internalCode).query(Long.class).single();
    }

    private static long sale(long storeId, long userId, long customerId, String createdAt, boolean voided) {
        String number = "TRK-" + (++invoice);
        LocalDateTime at = LocalDateTime.parse(createdAt);
        jdbc.sql("INSERT INTO sales (invoice_number, customer_id, total_amount, cash_received, cash_change, user_id, "
                        + "store_id, created_at, voided_at) VALUES (:n, :c, 0, 0, 0, :u, :s, :at, :v)")
                .param("n", number).param("c", customerId).param("u", userId).param("s", storeId).param("at", at)
                .param("v", voided ? at.plusHours(1) : null).update();
        return jdbc.sql("SELECT id FROM sales WHERE invoice_number = :n").param("n", number).query(Long.class).single();
    }

    private static long line(long saleId, long productId, int quantity, int units, String subtotal, boolean weighed) {
        jdbc.sql("INSERT INTO sale_items (sale_id, product_id, item_type, item_name, quantity, units, unit_price, subtotal, "
                        + "discount_amount, tax_rate, tax_amount, sold_by_weight) "
                        + "VALUES (:sale, :p, 'PRODUCT', 'line', :q, :u, :st, :st, 0, 0, 0, :w)")
                .param("sale", saleId).param("p", productId).param("q", quantity).param("u", units)
                .param("st", new BigDecimal(subtotal)).param("w", weighed).update();
        return jdbc.sql("SELECT MAX(id) FROM sale_items WHERE sale_id = :sale").param("sale", saleId).query(Long.class).single();
    }

    private static void returnOf(long saleId, long storeId, long userId, long saleItemId, long productId, int units,
                                 String subtotal) {
        jdbc.sql("INSERT INTO sale_returns (sale_id, store_id, user_id, total_refund, created_at) "
                        + "VALUES (:sale, :s, :u, :t, CURRENT_TIMESTAMP)")
                .param("sale", saleId).param("s", storeId).param("u", userId).param("t", new BigDecimal(subtotal)).update();
        long returnId = jdbc.sql("SELECT MAX(id) FROM sale_returns WHERE sale_id = :sale").param("sale", saleId)
                .query(Long.class).single();
        jdbc.sql("INSERT INTO sale_return_items (sale_return_id, sale_item_id, product_id, quantity, units, unit_price, subtotal) "
                        + "VALUES (:r, :si, :p, :q, :q, :st, :st)")
                .param("r", returnId).param("si", saleItemId).param("p", productId).param("q", units)
                .param("st", new BigDecimal(subtotal)).update();
    }
}
