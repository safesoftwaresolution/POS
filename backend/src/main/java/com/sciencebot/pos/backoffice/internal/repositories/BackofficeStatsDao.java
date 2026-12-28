package com.sciencebot.pos.backoffice.internal.repositories;

import com.sciencebot.pos.backoffice.BackofficeStatsDto;
import com.sciencebot.pos.backoffice.BackofficeStatsDto.CountItem;
import com.sciencebot.pos.backoffice.BackofficeStatsDto.Kpis;
import com.sciencebot.pos.backoffice.BackofficeStatsDto.Totals;
import com.sciencebot.pos.backoffice.BackofficeStatsDto.DayPoint;
import com.sciencebot.pos.backoffice.BackofficeStatsDto.TopStore;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lectura agregada para el panel de estadísticas del backoffice: bypassa JPA con SQL nativo
 * (SUM/COUNT/GROUP BY), igual que el módulo reports y {@link OnboardingStatsDao}.
 */
@Repository
public class BackofficeStatsDao {

    private static final int DAYS = 30;
    private static final int TOP_STORES = 5;

    private final JdbcClient jdbcClient;

    public BackofficeStatsDao(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public BackofficeStatsDto overview() {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfToday = today.atStartOfDay();
        LocalDate firstDay = today.minusDays(DAYS - 1);
        LocalDateTime seriesStart = firstDay.atStartOfDay();

        return new BackofficeStatsDto(
                kpis(startOfToday),
                totals(),
                countBy("SELECT status AS k, COUNT(*) AS c FROM stores GROUP BY status ORDER BY c DESC"),
                countBy("SELECT p.name AS k, COUNT(*) AS c FROM stores s JOIN plans p ON p.code = s.plan_code "
                        + "GROUP BY p.name, p.sort_order ORDER BY p.sort_order"),
                countBy("SELECT role AS k, COUNT(*) AS c FROM users WHERE active = TRUE GROUP BY role ORDER BY c DESC"),
                countBy("SELECT status AS k, COUNT(*) AS c FROM electronic_invoices GROUP BY status ORDER BY c DESC"),
                dailySeries("SELECT CAST(created_at AS DATE) AS d, COUNT(*) AS c, CAST(0 AS DECIMAL(14,2)) AS a "
                        + "FROM stores WHERE created_at >= :since GROUP BY CAST(created_at AS DATE)", seriesStart, firstDay),
                dailySeries("SELECT CAST(created_at AS DATE) AS d, COUNT(*) AS c, COALESCE(SUM(total_amount), 0) AS a "
                        + "FROM sales WHERE voided_at IS NULL AND created_at >= :since GROUP BY CAST(created_at AS DATE)", seriesStart, firstDay),
                topStoresBySales(startOfToday));
    }

    private Kpis kpis(LocalDateTime startOfToday) {
        long totalStores = scalar("SELECT COUNT(*) FROM stores");
        long activeStores = scalar("SELECT COUNT(*) FROM stores WHERE status = 'ACTIVE'");
        long activeUsers = scalar("SELECT COUNT(*) FROM users WHERE active = TRUE");
        long newStores = jdbcClient.sql("SELECT COUNT(*) FROM stores WHERE created_at >= :since")
                .param("since", startOfToday).query(Long.class).single();
        long sales = jdbcClient.sql("SELECT COUNT(*) FROM sales WHERE voided_at IS NULL AND created_at >= :since")
                .param("since", startOfToday).query(Long.class).single();
        BigDecimal salesAmount = jdbcClient.sql("SELECT COALESCE(SUM(total_amount), 0) FROM sales WHERE voided_at IS NULL AND created_at >= :since")
                .param("since", startOfToday).query(BigDecimal.class).single();
        long storesWithSales = jdbcClient.sql("SELECT COUNT(DISTINCT store_id) FROM sales WHERE voided_at IS NULL AND created_at >= :since")
                .param("since", startOfToday).query(Long.class).single();
        long atLimit = scalar("""
                SELECT COUNT(*) FROM stores s JOIN plans p ON p.code = s.plan_code
                WHERE (SELECT COUNT(*) FROM users u WHERE u.store_id = s.id AND u.active = TRUE)
                      >= 1 + p.max_additional_users
                """);
        return new Kpis(totalStores, activeStores, activeUsers, newStores, sales, salesAmount, storesWithSales, atLimit);
    }

    private Totals totals() {
        long sales = scalar("SELECT COUNT(*) FROM sales WHERE voided_at IS NULL");
        BigDecimal salesAmount = jdbcClient.sql("SELECT COALESCE(SUM(total_amount), 0) FROM sales WHERE voided_at IS NULL")
                .query(BigDecimal.class).single();
        // Una venta mixta reparte su importe entre sus pagos (sale_payments); el resto paga con un solo método.
        BigDecimal cash = jdbcClient.sql("""
                SELECT COALESCE(SUM(COALESCE(p.amount, s.total_amount)), 0)
                FROM sales s LEFT JOIN sale_payments p ON p.sale_id = s.id
                WHERE s.voided_at IS NULL AND COALESCE(p.payment_method, s.payment_method, 'CASH') = 'CASH'
                """).query(BigDecimal.class).single();
        return new Totals(sales, salesAmount, cash, salesAmount.subtract(cash),
                scalar("SELECT COUNT(*) FROM products WHERE active = TRUE"),
                scalar("SELECT COUNT(*) FROM customers WHERE active = TRUE"),
                scalar("SELECT COUNT(*) FROM stores"),
                scalar("SELECT COUNT(*) FROM users WHERE active = TRUE"));
    }

    private List<TopStore> topStoresBySales(LocalDateTime since) {
        return jdbcClient.sql("""
                SELECT s.id, s.name, COUNT(sa.id) AS sales, COALESCE(SUM(sa.total_amount), 0) AS amount
                FROM sales sa JOIN stores s ON s.id = sa.store_id
                WHERE sa.voided_at IS NULL AND sa.created_at >= :since
                GROUP BY s.id, s.name
                ORDER BY amount DESC, sales DESC
                LIMIT :top
                """).param("since", since).param("top", TOP_STORES)
                .query((rs, i) -> new TopStore(rs.getLong("id"), rs.getString("name"),
                        rs.getLong("sales"), rs.getBigDecimal("amount"))).list();
    }

    private long scalar(String sql) {
        return jdbcClient.sql(sql).query(Long.class).single();
    }

    private List<CountItem> countBy(String sql) {
        return jdbcClient.sql(sql).query((rs, i) -> new CountItem(rs.getString("k"), rs.getLong("c"))).list();
    }

    /** Agrupa por día y completa con ceros los días sin datos, para que la serie no tenga huecos. */
    private List<DayPoint> dailySeries(String sql, LocalDateTime since, LocalDate firstDay) {
        Map<LocalDate, DayPoint> byDay = new HashMap<>();
        jdbcClient.sql(sql).param("since", since).query((rs, i) -> {
            LocalDate day = rs.getDate("d").toLocalDate();
            byDay.put(day, new DayPoint(day.toString(), rs.getLong("c"), rs.getBigDecimal("a")));
            return day;
        }).list();

        List<DayPoint> series = new ArrayList<>();
        for (int i = 0; i < DAYS; i++) {
            LocalDate day = firstDay.plusDays(i);
            series.add(byDay.getOrDefault(day, new DayPoint(day.toString(), 0, BigDecimal.ZERO)));
        }
        return series;
    }
}
