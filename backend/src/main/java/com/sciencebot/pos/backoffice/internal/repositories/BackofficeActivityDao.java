package com.sciencebot.pos.backoffice.internal.repositories;

import com.sciencebot.pos.backoffice.BackofficeActivityDto;
import com.sciencebot.pos.backoffice.BackofficeActivityDto.StoreActivity;
import com.sciencebot.pos.backoffice.BackofficeActivityDto.UserActivity;
import com.sciencebot.pos.backoffice.BackofficeActivityEventDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Lectura de la actividad de un día en todos los locales, con SQL nativo como el resto del backoffice. Cada tabla que
 * guarda quién hizo algo aporta sus filas a una misma forma, y de ahí salen tanto el resumen como el detalle. El
 * stock que mueven ventas, devoluciones y compras no se repite: ya lo cuentan esas operaciones.
 */
@Repository
public class BackofficeActivityDao {

    private static final String EVENTS = """
            SELECT s.store_id, s.user_id, s.created_at AS happened_at, CAST('SALE' AS VARCHAR(20)) AS event_type, s.id AS ref_id,
                   s.invoice_number AS ref, CAST(NULL AS VARCHAR(500)) AS detail, s.total_amount AS amount,
                   CAST(NULL AS DECIMAL(12,2)) AS difference, s.payment_method AS payment_method
            FROM sales s WHERE s.voided_at IS NULL AND s.created_at >= :from AND s.created_at < :to
            UNION ALL
            SELECT r.store_id, r.user_id, r.created_at, 'RETURN', r.id, s.invoice_number, r.reason, r.total_refund,
                   NULL, NULL
            FROM sale_returns r JOIN sales s ON s.id = r.sale_id WHERE r.created_at >= :from AND r.created_at < :to
            UNION ALL
            SELECT c.store_id, c.user_id, c.opened_at, 'CASH_OPEN', c.id, NULL, NULL, c.opening_float, NULL, NULL
            FROM cash_sessions c WHERE c.opened_at >= :from AND c.opened_at < :to
            UNION ALL
            SELECT c.store_id, COALESCE(c.closed_by_user_id, c.user_id), c.closed_at, 'CASH_CLOSE', c.id, NULL, c.note,
                   c.counted_cash, c.difference, NULL
            FROM cash_sessions c WHERE c.closed_at >= :from AND c.closed_at < :to
            UNION ALL
            SELECT m.store_id, m.user_id, m.created_at,
                   CASE WHEN m.type = 'IN' THEN 'CASH_IN' ELSE 'CASH_OUT' END, m.id, NULL, m.reason, m.amount, NULL, NULL
            FROM cash_movements m WHERE m.created_at >= :from AND m.created_at < :to
            UNION ALL
            SELECT p.store_id, p.user_id, p.created_at, 'PURCHASE', p.id, su.company_name, p.invoice_number,
                   p.total_amount, NULL, NULL
            FROM purchases p LEFT JOIN suppliers su ON su.id = p.supplier_id
            WHERE p.created_at >= :from AND p.created_at < :to
            UNION ALL
            SELECT i.store_id, i.user_id, i.created_at, 'INVENTORY', i.id, pr.name,
                   i.movement_type || ' ' || CAST(i.quantity AS VARCHAR(20)) || COALESCE(': ' || i.reason, ''),
                   NULL, NULL, NULL
            FROM inventory_movements i LEFT JOIN products pr ON pr.id = i.product_id
            WHERE i.created_at >= :from AND i.created_at < :to
              AND i.movement_type NOT IN ('VENTA', 'DEVOLUCION_VENTA', 'COMPRA')
            UNION ALL
            SELECT cm.store_id, cm.user_id, cm.created_at, 'CREDIT_PAYMENT', cm.id, cu.full_name, cm.note, cm.amount,
                   NULL, cm.payment_method
            FROM credit_movements cm LEFT JOIN customers cu ON cu.id = cm.customer_id
            WHERE cm.created_at >= :from AND cm.created_at < :to AND cm.type = 'PAYMENT'
            UNION ALL
            SELECT f.store_id,
                   -- Finance rows are saved with the username only. A deleted user's name carries "~del<id>" and
                   -- can be registered again, so take whoever held it when the movement was recorded.
                   COALESCE(f.user_id, (SELECT u.id FROM users u
                       WHERE (u.username = f.username OR u.username = f.username || '~del' || CAST(u.id AS VARCHAR(20)))
                         AND u.created_at <= f.created_at
                       ORDER BY u.created_at DESC LIMIT 1)) AS user_id,
                   f.created_at, CAST(f.type AS VARCHAR(20)), f.id, f.category, f.description, f.amount, NULL,
                   f.payment_method
            FROM finance_movements f WHERE f.created_at >= :from AND f.created_at < :to
            """;

    private final JdbcClient jdbcClient;

    public BackofficeActivityDao(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public BackofficeActivityDto day(LocalDate date) {
        Map<Long, Map<Long, Totals>> stores = new LinkedHashMap<>();
        for (Row row : rows(date, "e.store_id IS NOT NULL AND e.user_id IS NOT NULL", Map.of())) {
            stores.computeIfAbsent(row.storeId(), id -> new LinkedHashMap<>())
                    .computeIfAbsent(row.userId(), id -> new Totals())
                    .add(row);
        }

        Map<Long, String> storeNames = storeNames(stores.keySet().stream().toList());
        Map<Long, Person> people = people(stores.values().stream()
                .flatMap(users -> users.keySet().stream()).distinct().toList());

        List<StoreActivity> result = new ArrayList<>();
        Totals day = new Totals();
        stores.forEach((storeId, users) -> {
            Totals store = new Totals();
            List<UserActivity> activity = new ArrayList<>();
            users.forEach((userId, totals) -> {
                store.add(totals);
                Person person = people.getOrDefault(userId, new Person("Usuario " + userId, "", ""));
                activity.add(new UserActivity(userId, person.fullName(), person.username(), person.role(),
                        totals.sales, totals.salesAmount, totals.refunds, totals.actions));
            });
            activity.sort(Comparator.comparing(UserActivity::salesAmount).reversed()
                    .thenComparing(UserActivity::fullName));
            day.add(store);
            result.add(new StoreActivity(storeId, storeNames.getOrDefault(storeId, "Local " + storeId),
                    store.sales, store.salesAmount, store.refunds, activity));
        });
        result.sort(Comparator.comparing(StoreActivity::salesAmount).reversed().thenComparing(StoreActivity::name));
        return new BackofficeActivityDto(date, day.sales, day.salesAmount, day.refunds, result);
    }

    public List<BackofficeActivityEventDto> events(LocalDate date, Long storeId, Long userId) {
        List<Row> rows = rows(date, "e.store_id = :storeId AND e.user_id = :userId",
                Map.of("storeId", storeId, "userId", userId));
        Map<Long, String> items = saleItems(rows.stream()
                .filter(r -> r.type().equals("SALE")).map(Row::refId).toList());
        return rows.stream()
                .map(r -> new BackofficeActivityEventDto(r.at().toLocalDateTime(), r.type(), r.reference(),
                        r.type().equals("SALE") ? items.get(r.refId()) : r.detail(),
                        r.amount(), r.difference(), r.paymentMethod()))
                .toList();
    }

    private List<Row> rows(LocalDate date, String filter, Map<String, Object> params) {
        return jdbcClient.sql("SELECT * FROM (" + EVENTS + ") e WHERE " + filter
                        + " ORDER BY e.happened_at, e.ref_id")
                .param("from", date.atStartOfDay())
                .param("to", date.plusDays(1).atStartOfDay())
                .params(params)
                .query((rs, i) -> new Row(
                        rs.getObject("store_id", Long.class), rs.getObject("user_id", Long.class),
                        rs.getTimestamp("happened_at"), rs.getString("event_type"), rs.getLong("ref_id"),
                        rs.getString("ref"), rs.getString("detail"), rs.getBigDecimal("amount"),
                        rs.getBigDecimal("difference"), rs.getString("payment_method")))
                .list();
    }

    /** "2 x Camisa, 1 x Pantalón" por cada venta. */
    private Map<Long, String> saleItems(List<Long> saleIds) {
        if (saleIds.isEmpty()) {
            return Map.of();
        }
        return jdbcClient.sql("""
                        SELECT si.sale_id, si.quantity, COALESCE(si.item_name, p.name) AS name, si.presentation_name
                        FROM sale_items si LEFT JOIN products p ON p.id = si.product_id
                        WHERE si.sale_id IN (:ids) ORDER BY si.id
                        """)
                .param("ids", saleIds)
                .query((rs, i) -> {
                    String presentation = rs.getString("presentation_name");
                    return Map.entry(rs.getLong("sale_id"), rs.getInt("quantity") + " x " + rs.getString("name")
                            + (presentation == null ? "" : " (" + presentation + ")"));
                })
                .list().stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey,
                        Collectors.mapping(Map.Entry::getValue, Collectors.joining(", "))));
    }

    private Map<Long, String> storeNames(List<Long> ids) {
        Map<Long, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            jdbcClient.sql("SELECT id, name FROM stores WHERE id IN (:ids)").param("ids", ids)
                    .query((rs, i) -> names.put(rs.getLong("id"), rs.getString("name"))).list();
        }
        return names;
    }

    private Map<Long, Person> people(List<Long> ids) {
        Map<Long, Person> people = new HashMap<>();
        if (!ids.isEmpty()) {
            jdbcClient.sql("SELECT id, username, full_name, role FROM users WHERE id IN (:ids)").param("ids", ids)
                    .query((rs, i) -> {
                        // A deleted user's username carries a "~del<id>" suffix so it can be registered again.
                        Person person = new Person(rs.getString("full_name"),
                                rs.getString("username").replaceFirst("~del\\d+$", ""), rs.getString("role"));
                        people.put(rs.getLong("id"), person);
                        return person;
                    }).list();
        }
        return people;
    }

    private record Row(Long storeId, Long userId, Timestamp at, String type, long refId, String reference,
                       String detail, BigDecimal amount, BigDecimal difference, String paymentMethod) {}

    private record Person(String fullName, String username, String role) {}

    private static final class Totals {
        private long sales;
        private long actions;
        private BigDecimal salesAmount = BigDecimal.ZERO;
        private BigDecimal refunds = BigDecimal.ZERO;

        private void add(Row row) {
            actions++;
            if (row.type().equals("SALE")) {
                sales++;
                salesAmount = salesAmount.add(row.amount());
            } else if (row.type().equals("RETURN")) {
                refunds = refunds.add(row.amount());
            }
        }

        private void add(Totals other) {
            sales += other.sales;
            actions += other.actions;
            salesAmount = salesAmount.add(other.salesAmount);
            refunds = refunds.add(other.refunds);
        }
    }
}
