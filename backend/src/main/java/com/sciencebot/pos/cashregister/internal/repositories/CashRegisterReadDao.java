package com.sciencebot.pos.cashregister.internal.repositories;

import com.sciencebot.pos.cashregister.CashSessionStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Read side of the cash sessions: native SQL aggregations over sales, credit payments and returns, so the totals are
 * never kept in a column that every sale would have to update (no contention, no lost updates).
 */
@Repository
public class CashRegisterReadDao {

    /** What a session has moved so far. */
    public record LiveTotals(BigDecimal cashSales, BigDecimal cashPayments, BigDecimal cashRefunds, long salesCount,
                             Map<String, BigDecimal> byMethod, BigDecimal cashIn, BigDecimal cashOut) {
        public static LiveTotals empty() {
            return new LiveTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0, new LinkedHashMap<>(), BigDecimal.ZERO, BigDecimal.ZERO);
        }

        /** Opening float + cash sales + cash credit payments - cash refunds + money put in - money taken out. */
        public BigDecimal expectedCash(BigDecimal openingFloat) {
            return openingFloat.add(cashSales).add(cashPayments).subtract(cashRefunds).add(cashIn).subtract(cashOut);
        }
    }

    /** A session row with the usernames already joined. */
    public record SessionRow(Long id, Long userId, String username, CashSessionStatus status, BigDecimal openingFloat,
                             LocalDateTime openedAt, LocalDateTime closedAt, String closedByUsername,
                             BigDecimal expectedCash, BigDecimal countedCash, BigDecimal difference, String note) {
    }

    private static final String SELECT_ROW = """
            SELECT s.id, s.user_id, u.username, s.status, s.opening_float, s.opened_at, s.closed_at,
                   cu.username AS closed_by_username, s.expected_cash, s.counted_cash, s.difference, s.note
            FROM cash_sessions s
            LEFT JOIN users u ON u.id = s.user_id
            LEFT JOIN users cu ON cu.id = s.closed_by_user_id
            """;

    private final JdbcClient jdbc;

    public CashRegisterReadDao(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SessionRow> findRow(Long id, Long storeId) {
        return jdbc.sql(SELECT_ROW + " WHERE s.id = :id AND s.store_id = :storeId")
                .param("id", id).param("storeId", storeId)
                .query((rs, i) -> mapRow(rs)).optional();
    }

    public List<SessionRow> findRows(Long storeId, Long userId, CashSessionStatus status,
                                     LocalDateTime from, LocalDateTime to, int limit, long offset) {
        StringBuilder sql = new StringBuilder(SELECT_ROW).append(" WHERE s.store_id = :storeId");
        Map<String, Object> params = new HashMap<>();
        params.put("storeId", storeId);
        appendFilters(sql, params, userId, status, from, to);
        sql.append(" ORDER BY s.opened_at DESC, s.id DESC LIMIT :limit OFFSET :offset");
        params.put("limit", limit);
        params.put("offset", offset);
        return jdbc.sql(sql.toString()).params(params).query((rs, i) -> mapRow(rs)).list();
    }

    public long count(Long storeId, Long userId, CashSessionStatus status, LocalDateTime from, LocalDateTime to) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM cash_sessions s WHERE s.store_id = :storeId");
        Map<String, Object> params = new HashMap<>();
        params.put("storeId", storeId);
        appendFilters(sql, params, userId, status, from, to);
        return jdbc.sql(sql.toString()).params(params).query(Long.class).single();
    }

    private static void appendFilters(StringBuilder sql, Map<String, Object> params, Long userId,
                                      CashSessionStatus status, LocalDateTime from, LocalDateTime to) {
        if (userId != null) {
            sql.append(" AND s.user_id = :userId");
            params.put("userId", userId);
        }
        if (status != null) {
            sql.append(" AND s.status = :status");
            params.put("status", status.name());
        }
        if (from != null) {
            sql.append(" AND s.opened_at >= :from");
            params.put("from", from);
        }
        if (to != null) {
            sql.append(" AND s.opened_at <= :to");
            params.put("to", to);
        }
    }

    /** Live totals of the given sessions (sessions without movements get empty totals). */
    public Map<Long, LiveTotals> liveTotals(Collection<Long> sessionIds) {
        Map<Long, LiveTotals> result = new HashMap<>();
        if (sessionIds.isEmpty()) {
            return result;
        }
        Map<Long, Map<String, BigDecimal>> byMethod = new HashMap<>();
        Map<Long, Long> counts = new HashMap<>();
        jdbc.sql("SELECT cash_session_id AS sid, COUNT(*) AS n FROM sales WHERE cash_session_id IN (:ids) AND voided_at IS NULL GROUP BY cash_session_id")
                .param("ids", sessionIds)
                .query((rs, i) -> counts.put(rs.getLong("sid"), rs.getLong("n"))).list();
        // A sale paid with two methods has one row per part in sale_payments; the others have none.
        jdbc.sql("""
                SELECT s.cash_session_id AS sid, COALESCE(p.payment_method, s.payment_method) AS method,
                       COALESCE(SUM(COALESCE(p.amount, s.total_amount)), 0) AS total
                FROM sales s LEFT JOIN sale_payments p ON p.sale_id = s.id
                WHERE s.cash_session_id IN (:ids) AND s.voided_at IS NULL
                GROUP BY s.cash_session_id, COALESCE(p.payment_method, s.payment_method)
                """).param("ids", sessionIds)
                .query((rs, i) -> {
                    Long sid = rs.getLong("sid");
                    byMethod.computeIfAbsent(sid, k -> new LinkedHashMap<>()).put(rs.getString("method"), rs.getBigDecimal("total"));
                    return sid;
                }).list();

        Map<Long, BigDecimal> payments = new HashMap<>();
        jdbc.sql("""
                SELECT cash_session_id AS sid, COALESCE(SUM(amount), 0) AS total
                FROM credit_movements
                WHERE cash_session_id IN (:ids) AND type = 'PAYMENT' AND COALESCE(payment_method, 'CASH') = 'CASH'
                GROUP BY cash_session_id
                """).param("ids", sessionIds)
                .query((rs, i) -> payments.put(rs.getLong("sid"), rs.getBigDecimal("total"))).list();

        Map<Long, BigDecimal> refunds = new HashMap<>();
        jdbc.sql("""
                SELECT cash_session_id AS sid, COALESCE(SUM(cash_refund), 0) AS total
                FROM sale_returns WHERE cash_session_id IN (:ids) GROUP BY cash_session_id
                """).param("ids", sessionIds)
                .query((rs, i) -> refunds.put(rs.getLong("sid"), rs.getBigDecimal("total"))).list();

        Map<Long, BigDecimal> moneyIn = new HashMap<>();
        Map<Long, BigDecimal> moneyOut = new HashMap<>();
        jdbc.sql("""
                SELECT session_id AS sid, type, COALESCE(SUM(amount), 0) AS total
                FROM cash_movements WHERE session_id IN (:ids) GROUP BY session_id, type
                """).param("ids", sessionIds)
                .query((rs, i) -> ("IN".equals(rs.getString("type")) ? moneyIn : moneyOut)
                        .put(rs.getLong("sid"), rs.getBigDecimal("total"))).list();

        for (Long id : sessionIds) {
            Map<String, BigDecimal> methods = byMethod.getOrDefault(id, new LinkedHashMap<>());
            result.put(id, new LiveTotals(methods.getOrDefault("CASH", BigDecimal.ZERO),
                    payments.getOrDefault(id, BigDecimal.ZERO), refunds.getOrDefault(id, BigDecimal.ZERO),
                    counts.getOrDefault(id, 0L), methods,
                    moneyIn.getOrDefault(id, BigDecimal.ZERO), moneyOut.getOrDefault(id, BigDecimal.ZERO)));
        }
        return result;
    }

    /** How many non-voided sales of the session used each payment method (a split sale counts once per method). */
    public Map<String, Long> salesCountByMethod(Long sessionId) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT COALESCE(p.payment_method, s.payment_method) AS method, COUNT(DISTINCT s.id) AS n
                FROM sales s LEFT JOIN sale_payments p ON p.sale_id = s.id
                WHERE s.cash_session_id = :id AND s.voided_at IS NULL
                GROUP BY COALESCE(p.payment_method, s.payment_method)
                """).param("id", sessionId)
                .query((rs, i) -> result.put(rs.getString("method"), rs.getLong("n"))).list();
        return result;
    }

    /** Totals per payment method frozen at close time. */
    public Map<Long, Map<String, BigDecimal>> frozenTotals(Collection<Long> sessionIds) {
        Map<Long, Map<String, BigDecimal>> result = new HashMap<>();
        if (sessionIds.isEmpty()) {
            return result;
        }
        jdbc.sql("SELECT session_id, payment_method, amount FROM cash_session_totals WHERE session_id IN (:ids)")
                .param("ids", sessionIds)
                .query((rs, i) -> result.computeIfAbsent(rs.getLong("session_id"), k -> new LinkedHashMap<>())
                        .put(rs.getString("payment_method"), rs.getBigDecimal("amount")))
                .list();
        return result;
    }

    private static SessionRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new SessionRow(rs.getLong("id"), rs.getLong("user_id"), rs.getString("username"),
                CashSessionStatus.valueOf(rs.getString("status")), rs.getBigDecimal("opening_float"),
                rs.getObject("opened_at", LocalDateTime.class), rs.getObject("closed_at", LocalDateTime.class),
                rs.getString("closed_by_username"), rs.getBigDecimal("expected_cash"), rs.getBigDecimal("counted_cash"),
                rs.getBigDecimal("difference"), rs.getString("note"));
    }
}
