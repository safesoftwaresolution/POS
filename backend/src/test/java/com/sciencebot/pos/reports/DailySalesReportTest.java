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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the real SQL of /reports/daily-sales against the full Flyway schema on H2. */
class DailySalesReportTest {

    private static JdbcClient jdbc;
    private static long storeA;
    private static int invoice = 0;

    private final ReportServiceImpl service = new ReportServiceImpl(new ReportDaoJdbc(jdbc));

    @BeforeAll
    static void migrateAndSeed() {
        String url = "jdbc:h2:mem:daily_sales_report_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration").load().migrate();
        jdbc = JdbcClient.create(new DriverManagerDataSource(url, "sa", ""));

        // H2 2.4.x fails to validate a CHECK ... IN (...) from another connection (see CLAUDE.md).
        jdbc.sql("ALTER TABLE stores DROP CONSTRAINT IF EXISTS CK_stores_status").update();

        storeA = store("daily-a@test.com");
        long storeB = store("daily-b@test.com");
        long userA = user(storeA, "daily-user-a");
        long userB = user(storeB, "daily-user-b");
        long customerA = customer(storeA, "1");
        long customerB = customer(storeB, "2");

        sale(storeA, userA, customerA, "2026-12-30T00:00:00", "10000");
        sale(storeA, userA, customerA, "2026-12-30T18:00:00", "5000");
        sale(storeA, userA, customerA, "2026-12-31T23:59:59", "20000");
        sale(storeA, userA, customerA, "2027-01-01T00:00:00", "7000");   // outside the range
        sale(storeA, userA, customerA, "2026-12-31T10:00:00", "900");    // voided below
        jdbc.sql("UPDATE sales SET voided_at = created_at WHERE total_amount = 900").update();
        sale(storeB, userB, customerB, "2026-12-30T09:00:00", "99999");  // another store
        saleReturn(storeA, "2026-12-31T12:00:00", "3000");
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
    void totalsEachDayAndTheWholeRange_netOfReturns() {
        DailySalesReportDto report = service.getDailySalesReport(LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31));

        assertEquals(3, report.salesCount());
        assertAmount("35000", report.totalSold());
        assertAmount("3000", report.totalReturned());
        assertAmount("32000", report.netTotal());
        assertAmount("35000", report.totalByPaymentMethod().get("CASH"));
        assertEquals(List.of(LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31)),
                report.days().stream().map(DailySalesDto::date).toList());
        assertEquals(2, report.days().get(0).salesCount());
        assertAmount("15000", report.days().get(0).netTotal());
        assertAmount("20000", report.days().get(1).totalSold());
        assertAmount("17000", report.days().get(1).netTotal());
    }

    @Test
    void noSalesInRange_returnsZeros() {
        DailySalesReportDto report = service.getDailySalesReport(LocalDate.of(2020, 1, 1), LocalDate.of(2020, 1, 2));

        assertTrue(report.days().isEmpty());
        assertAmount("0", report.netTotal());
    }

    @Test
    void invertedOrTooLongRange_isRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.getDailySalesReport(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.getDailySalesReport(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2)));
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "expected " + expected + " but was " + actual);
    }

    private static void saleReturn(long storeId, String createdAt, String total) {
        long saleId = jdbc.sql("SELECT MIN(id) FROM sales WHERE store_id = :s").param("s", storeId).query(Long.class).single();
        jdbc.sql("INSERT INTO sale_returns (sale_id, store_id, user_id, total_refund, created_at) "
                + "SELECT id, store_id, user_id, :t, :at FROM sales WHERE id = :sale AND store_id = :s")
                .param("sale", saleId).param("s", storeId).param("t", new BigDecimal(total))
                .param("at", LocalDateTime.parse(createdAt)).update();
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

    private static void sale(long storeId, long userId, long customerId, String createdAt, String total) {
        jdbc.sql("INSERT INTO sales (invoice_number, customer_id, total_amount, cash_received, cash_change, user_id, "
                + "store_id, created_at) VALUES (:n, :c, :t, :t, 0, :u, :s, :at)")
                .param("n", "DAY-" + (++invoice)).param("c", customerId).param("t", new BigDecimal(total))
                .param("u", userId).param("s", storeId).param("at", LocalDateTime.parse(createdAt)).update();
    }
}
