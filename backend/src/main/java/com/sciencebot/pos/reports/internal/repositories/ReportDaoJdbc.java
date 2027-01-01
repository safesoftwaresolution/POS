package com.sciencebot.pos.reports.internal.repositories;

import com.sciencebot.pos.reports.ProfitabilityReportDto;
import com.sciencebot.pos.reports.SalesHeatmapCellDto;
import com.sciencebot.pos.reports.StockReportDto;
import com.sciencebot.pos.reports.TopProductDto;
import com.sciencebot.pos.reports.TrackedProductPaymentDto;
import com.sciencebot.pos.reports.TrackedProductPresentationDto;
import com.sciencebot.pos.reports.TrackedProductRevenueDto;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.ExpiringProductProjection;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.PaymentMethodTotalProjection;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.SalesTotalsProjection;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.SellerSaleProjection;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.SupplierPurchaseProjection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class ReportDaoJdbc implements ReportDao {

    /**
     * Loose units sold per product in a store and period (needs :storeId, :from, :to): product lines plus the products
     * that left inside combos (RN-COMBO-007), from the copy each combo line keeps.
     */
    private static final String UNITS_SOLD_PER_PRODUCT = """
            SELECT si.product_id AS product_id, si.units AS units
            FROM sale_items si
            JOIN sales s ON s.id = si.sale_id
            WHERE si.product_id IS NOT NULL
              AND s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
            UNION ALL
            SELECT c.product_id AS product_id, c.units AS units
            FROM sale_item_components c
            JOIN sale_items si ON si.id = c.sale_item_id
            JOIN sales s ON s.id = si.sale_id
            WHERE s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
            """;

    private final JdbcClient jdbcClient;

    public ReportDaoJdbc(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public SalesTotalsProjection findSalesTotals(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                COALESCE(SUM(s.total_amount), 0) AS totalSold,
                COUNT(s.id) AS transactionCount
            FROM sales s
            WHERE s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(SalesTotalsProjection.class)
                .single();
    }

    @Override
    public List<SellerSaleProjection> findSalesBySeller(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                COALESCE(u.username, 'Desconocido') AS sellerName,
                COALESCE(SUM(s.total_amount), 0) AS totalAmount
            FROM sales s
            LEFT JOIN users u ON u.id = s.user_id
            WHERE s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
            GROUP BY u.username
            ORDER BY totalAmount DESC
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(SellerSaleProjection.class)
                .list();
    }

    @Override
    public List<ReportProjections.DailyAmountProjection> findSalesByDay(Long storeId, LocalDateTime from, LocalDateTime to) {
        return findByDay("""
            SELECT CAST(s.created_at AS DATE) AS report_day, COUNT(s.id) AS entry_count,
                   COALESCE(SUM(s.total_amount), 0) AS total_amount
            FROM sales s
            WHERE s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
            GROUP BY CAST(s.created_at AS DATE)
            ORDER BY report_day
            """, storeId, from, to);
    }

    @Override
    public List<ReportProjections.DailyAmountProjection> findReturnsByDay(Long storeId, LocalDateTime from, LocalDateTime to) {
        return findByDay("""
            SELECT CAST(r.created_at AS DATE) AS report_day, COUNT(r.id) AS entry_count,
                   COALESCE(SUM(r.total_refund), 0) AS total_amount
            FROM sale_returns r
            WHERE r.store_id = :storeId AND r.created_at >= :from AND r.created_at <= :to
            GROUP BY CAST(r.created_at AS DATE)
            ORDER BY report_day
            """, storeId, from, to);
    }

    private List<ReportProjections.DailyAmountProjection> findByDay(String sql, Long storeId, LocalDateTime from,
                                                                    LocalDateTime to) {
        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query((rs, i) -> new ReportProjections.DailyAmountProjection(rs.getDate("report_day").toLocalDate(),
                        rs.getLong("entry_count"), rs.getBigDecimal("total_amount")))
                .list();
    }

    @Override
    public List<SalesHeatmapCellDto> findSalesHeatmap(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                EXTRACT(ISODOW FROM s.created_at) AS dayOfWeek,
                EXTRACT(HOUR FROM s.created_at) AS hourOfDay,
                COUNT(s.id) AS transactionCount,
                COALESCE(SUM(s.total_amount), 0) AS totalSold
            FROM sales s
            WHERE s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
            GROUP BY EXTRACT(ISODOW FROM s.created_at), EXTRACT(HOUR FROM s.created_at)
            ORDER BY dayOfWeek, hourOfDay
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(SalesHeatmapCellDto.class)
                .list();
    }

    /** A weighed product sold grams and ranks by its kilos, so 50 kg does not count as 50.000 units. */
    @Override
    public List<TopProductDto> findTopSellingProducts(Long storeId, LocalDateTime from, LocalDateTime to, int limit) {
        String sql = """
            SELECT
                p.id AS productId,
                p.name AS productName,
                COALESCE(SUM(sold.units), 0) AS quantitySold,
                p.sold_by_weight AS soldByWeight
            FROM (%s) sold
            JOIN products p ON p.id = sold.product_id
            GROUP BY p.id, p.name, p.sold_by_weight
            ORDER BY CASE WHEN p.sold_by_weight THEN COALESCE(SUM(sold.units), 0) / 1000.0
                          ELSE COALESCE(SUM(sold.units), 0) END DESC
            LIMIT :limit
            """.formatted(UNITS_SOLD_PER_PRODUCT);

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .param("limit", limit)
                .query(TopProductDto.class)
                .list();
    }

    /**
     * Products the administrator marked (products.track_revenue): what each one sold in the period as a product line
     * (packs included, combos not: a combo's price cannot be split per product), net of the returns of those lines.
     * A marked product without sales comes out in zero.
     */
    @Override
    public List<TrackedProductRevenueDto> findTrackedProductsRevenue(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                p.id AS productId,
                p.name AS productName,
                p.sold_by_weight AS soldByWeight,
                COALESCE(sold.units, 0) - COALESCE(ret.units, 0) AS quantitySold,
                COALESCE(sold.sales, 0) AS salesCount,
                COALESCE(sold.amount, 0) AS grossAmount,
                COALESCE(ret.amount, 0) AS returnedAmount,
                COALESCE(sold.amount, 0) - COALESCE(ret.amount, 0) AS netAmount
            FROM products p
            LEFT JOIN (
                SELECT si.product_id AS product_id, SUM(si.units) AS units,
                       COUNT(DISTINCT si.sale_id) AS sales, SUM(si.subtotal) AS amount
                FROM sale_items si
                JOIN sales s ON s.id = si.sale_id
                WHERE si.item_type = 'PRODUCT'
                  AND s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
                GROUP BY si.product_id
            ) sold ON sold.product_id = p.id
            LEFT JOIN (
                SELECT si.product_id AS product_id, SUM(ri.units) AS units, SUM(ri.subtotal) AS amount
                FROM sale_return_items ri
                JOIN sale_items si ON si.id = ri.sale_item_id
                JOIN sales s ON s.id = si.sale_id
                WHERE si.item_type = 'PRODUCT'
                  AND s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
                GROUP BY si.product_id
            ) ret ON ret.product_id = p.id
            WHERE p.store_id = :storeId AND p.track_revenue = TRUE
            ORDER BY netAmount DESC, p.name
            """;

        List<TrackedTotals> totals = jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(TrackedTotals.class)
                .list();
        Map<Long, List<TrackedProductPaymentDto>> payments = findTrackedProductsPayments(storeId, from, to);
        Map<Long, List<TrackedProductPresentationDto>> presentations =
                findTrackedProductsPresentations(storeId, from, to);
        return totals.stream()
                .map(t -> new TrackedProductRevenueDto(t.productId(), t.productName(), t.soldByWeight(), t.quantitySold(),
                        t.salesCount(), t.grossAmount(), t.returnedAmount(), t.netAmount(),
                        payments.getOrDefault(t.productId(), List.of()),
                        presentations.getOrDefault(t.productId(), List.of())))
                .toList();
    }

    private record TrackedPresentationRow(Long productId, String name, long quantity) {}

    /**
     * Presentations sold per marked product, net of returns (quantity is in the presentation sold, not in loose units).
     * Only products that sold at least one pack in the period get rows; their loose sales come out with a null name.
     */
    private Map<Long, List<TrackedProductPresentationDto>> findTrackedProductsPresentations(Long storeId,
            LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT part.product_id AS productId, part.name AS name, SUM(part.quantity) AS quantity
            FROM (
                SELECT si.product_id AS product_id, si.presentation_name AS name, SUM(si.quantity) AS quantity
                FROM sale_items si
                JOIN sales s ON s.id = si.sale_id
                JOIN products p ON p.id = si.product_id
                WHERE si.item_type = 'PRODUCT' AND p.track_revenue = TRUE AND p.sold_by_weight = FALSE
                  AND s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
                GROUP BY si.product_id, si.presentation_name
                UNION ALL
                SELECT si.product_id AS product_id, si.presentation_name AS name, -SUM(ri.quantity) AS quantity
                FROM sale_return_items ri
                JOIN sale_items si ON si.id = ri.sale_item_id
                JOIN sales s ON s.id = si.sale_id
                JOIN products p ON p.id = si.product_id
                WHERE si.item_type = 'PRODUCT' AND p.track_revenue = TRUE AND p.sold_by_weight = FALSE
                  AND s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
                GROUP BY si.product_id, si.presentation_name
            ) part
            GROUP BY part.product_id, part.name
            ORDER BY part.product_id, CASE WHEN part.name IS NULL THEN 1 ELSE 0 END, part.name
            """;

        Map<Long, List<TrackedProductPresentationDto>> byProduct = new HashMap<>();
        jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(TrackedPresentationRow.class)
                .list()
                .forEach(r -> byProduct.computeIfAbsent(r.productId(), k -> new ArrayList<>())
                        .add(new TrackedProductPresentationDto(r.name(), r.quantity())));
        // A product that only sold loose units has nothing to break down.
        byProduct.values().removeIf(rows -> rows.stream().allMatch(r -> r.name() == null));
        return byProduct;
    }

    /** Row of the totals query; the payment split is added after it (see {@link #findTrackedProductsPayments}). */
    private record TrackedTotals(Long productId, String productName, boolean soldByWeight, long quantitySold,
                                 long salesCount, BigDecimal grossAmount, BigDecimal returnedAmount,
                                 BigDecimal netAmount) {}

    private record TrackedPaymentRow(Long productId, String method, long salesCount, BigDecimal amount) {}

    /**
     * What each marked product generated per payment method (net of returns). A sale paid with one method counts whole
     * for it; a split sale (sale_payments) shares each line in proportion to what each method paid, so the methods add
     * up to the product's net amount. A method counts a sale when it took any part of it.
     */
    private Map<Long, List<TrackedProductPaymentDto>> findTrackedProductsPayments(Long storeId, LocalDateTime from,
                                                                                  LocalDateTime to) {
        String sql = """
            SELECT part.product_id AS productId, part.method AS method,
                   SUM(part.sales) AS salesCount, SUM(part.amount) AS amount
            FROM (
                SELECT si.product_id AS product_id, COALESCE(sp.payment_method, s.payment_method) AS method,
                       COUNT(DISTINCT s.id) AS sales,
                       SUM(CASE WHEN sp.id IS NULL THEN si.subtotal
                                ELSE si.subtotal * sp.amount / NULLIF(pt.total, 0) END) AS amount
                FROM sale_items si
                JOIN sales s ON s.id = si.sale_id
                JOIN products p ON p.id = si.product_id
                LEFT JOIN sale_payments sp ON sp.sale_id = s.id
                LEFT JOIN (SELECT sale_id, SUM(amount) AS total FROM sale_payments GROUP BY sale_id) pt ON pt.sale_id = s.id
                WHERE si.item_type = 'PRODUCT' AND p.track_revenue = TRUE
                  AND s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
                GROUP BY si.product_id, COALESCE(sp.payment_method, s.payment_method)
                UNION ALL
                SELECT si.product_id AS product_id, COALESCE(sp.payment_method, s.payment_method) AS method,
                       0 AS sales,
                       -SUM(CASE WHEN sp.id IS NULL THEN ri.subtotal
                                 ELSE ri.subtotal * sp.amount / NULLIF(pt.total, 0) END) AS amount
                FROM sale_return_items ri
                JOIN sale_items si ON si.id = ri.sale_item_id
                JOIN sales s ON s.id = si.sale_id
                JOIN products p ON p.id = si.product_id
                LEFT JOIN sale_payments sp ON sp.sale_id = s.id
                LEFT JOIN (SELECT sale_id, SUM(amount) AS total FROM sale_payments GROUP BY sale_id) pt ON pt.sale_id = s.id
                WHERE si.item_type = 'PRODUCT' AND p.track_revenue = TRUE
                  AND s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
                GROUP BY si.product_id, COALESCE(sp.payment_method, s.payment_method)
            ) part
            GROUP BY part.product_id, part.method
            ORDER BY part.product_id, SUM(part.amount) DESC
            """;

        Map<Long, List<TrackedProductPaymentDto>> byProduct = new HashMap<>();
        jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(TrackedPaymentRow.class)
                .list()
                .forEach(r -> byProduct.computeIfAbsent(r.productId(), k -> new ArrayList<>())
                        .add(new TrackedProductPaymentDto(r.method(), r.salesCount(),
                                r.amount().setScale(2, RoundingMode.HALF_UP))));
        return byProduct;
    }

    @Override
    public List<StockReportDto> findStockReport(Long storeId, Boolean belowMinStock) {
        StringBuilder sql = new StringBuilder("""
            SELECT
                p.id AS productId,
                p.name AS productName,
                p.quantity_available AS quantityAvailable,
                p.min_stock AS minStock,
                CASE
                    WHEN p.quantity_available <= p.min_stock THEN 'Bajo Stock'
                    ELSE 'OK'
                END AS status
            FROM products p
            WHERE p.store_id = :storeId AND p.active = true
            """);

        if (Boolean.TRUE.equals(belowMinStock)) {
            sql.append(" AND p.quantity_available <= p.min_stock");
        }

        sql.append(" ORDER BY p.name ASC");

        return jdbcClient.sql(sql.toString())
                .param("storeId", storeId)
                .query(StockReportDto.class)
                .list();
    }

    @Override
    public List<ExpiringProductProjection> findExpiringProducts(Long storeId, LocalDate limit, int maxRows) {
        // Lo que queda de cada lote no se guarda: se deriva del stock del producto asumiendo que se vende primero lo
        // que vence primero. Consumido = max(0, total de lotes - stock); sale del lote que vence antes (empate por id).
        // "prior" = unidades de los lotes anteriores en ese orden. Misma regla que ProductLotAllocator (hay un test de paridad).
        String sql = """
            SELECT * FROM (
                SELECT
                    p.id AS productId,
                    p.name AS productName,
                    p.internal_code AS internalCode,
                    l.id AS lotId,
                    l.lot_code AS lotCode,
                    l.expiration_date AS expirationDate,
                    p.quantity_available AS quantityAvailable,
                    l.quantity - LEAST(l.quantity, GREATEST(0,
                        GREATEST(0, SUM(l.quantity) OVER (PARTITION BY l.product_id) - p.quantity_available)
                        - (SUM(l.quantity) OVER (PARTITION BY l.product_id ORDER BY l.expiration_date, l.id) - l.quantity)
                    )) AS lotRemaining
                FROM product_lots l
                JOIN products p ON p.id = l.product_id
                WHERE l.store_id = :storeId AND p.store_id = :storeId AND p.active = true
            ) lots
            WHERE lotRemaining > 0 AND expirationDate <= :limit
            ORDER BY expirationDate ASC, productName ASC, lotId ASC
            LIMIT :maxRows
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("limit", limit)
                .param("maxRows", maxRows)
                .query(ExpiringProductProjection.class)
                .list();
    }

    /**
     * A weighed product sold grams at prices per kilo, so its margin is divided by 1000 (weighed-products.md). Only
     * that branch divides: on PostgreSQL a numeric division widens the scale, and unit products keep their 2 decimals.
     */
    @Override
    public List<ProfitabilityReportDto> findProfitabilityReport(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                p.id AS productId,
                p.name AS productName,
                COALESCE(SUM(CASE WHEN p.sold_by_weight
                                  THEN ROUND((p.sale_price - p.purchase_price) * sold.units / 1000, 2)
                                  ELSE (p.sale_price - p.purchase_price) * sold.units END), 0) AS profitAmount
            FROM (%s) sold
            JOIN products p ON p.id = sold.product_id
            GROUP BY p.id, p.name, p.sale_price, p.purchase_price, p.sold_by_weight
            ORDER BY profitAmount DESC
            """.formatted(UNITS_SOLD_PER_PRODUCT);

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(ProfitabilityReportDto.class)
                .list();
    }

    @Override
    public BigDecimal findPurchasesTotal(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT COALESCE(SUM(p.total_amount), 0)
            FROM purchases p
            WHERE p.store_id = :storeId AND p.created_at >= :from AND p.created_at <= :to
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(BigDecimal.class)
                .single();
    }

    @Override
    public List<SupplierPurchaseProjection> findPurchasesBySupplier(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                COALESCE(sup.company_name, 'Proveedor Desconocido') AS supplierName,
                COALESCE(SUM(p.total_amount), 0) AS totalAmount
            FROM purchases p
            LEFT JOIN suppliers sup ON sup.id = p.supplier_id
            WHERE p.store_id = :storeId AND p.created_at >= :from AND p.created_at <= :to
            GROUP BY sup.company_name
            ORDER BY totalAmount DESC
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(SupplierPurchaseProjection.class)
                .list();
    }

    @Override
    public List<PaymentMethodTotalProjection> findSalesTotalsByPaymentMethod(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                COALESCE(p.payment_method, s.payment_method) AS paymentMethod,
                COALESCE(SUM(COALESCE(p.amount, s.total_amount)), 0) AS totalAmount
            FROM sales s
            LEFT JOIN sale_payments p ON p.sale_id = s.id
            WHERE s.store_id = :storeId AND s.voided_at IS NULL AND s.created_at >= :from AND s.created_at <= :to
            GROUP BY COALESCE(p.payment_method, s.payment_method)
            ORDER BY totalAmount DESC
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(PaymentMethodTotalProjection.class)
                .list();
    }

    @Override
    public List<SellerSaleProjection> findCashSalesBySeller(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                COALESCE(u.username, 'Desconocido') AS sellerName,
                COALESCE(SUM(COALESCE(p.amount, s.total_amount)), 0) AS totalAmount
            FROM sales s
            LEFT JOIN users u ON u.id = s.user_id
            LEFT JOIN sale_payments p ON p.sale_id = s.id
            WHERE s.store_id = :storeId AND s.voided_at IS NULL AND COALESCE(p.payment_method, s.payment_method) = 'CASH'
                AND s.created_at >= :from AND s.created_at <= :to
            GROUP BY u.username
            ORDER BY totalAmount DESC
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(SellerSaleProjection.class)
                .list();
    }

    @Override
    public List<PaymentMethodTotalProjection> findCreditPaymentsByMethod(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                COALESCE(m.payment_method, 'CASH') AS paymentMethod,
                COALESCE(SUM(m.amount), 0) AS totalAmount
            FROM credit_movements m
            WHERE m.store_id = :storeId AND m.type = 'PAYMENT'
                AND m.created_at >= :from AND m.created_at <= :to
            GROUP BY COALESCE(m.payment_method, 'CASH')
            ORDER BY totalAmount DESC
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(PaymentMethodTotalProjection.class)
                .list();
    }

    @Override
    public List<SellerSaleProjection> findCashCreditPaymentsBySeller(Long storeId, LocalDateTime from, LocalDateTime to) {
        String sql = """
            SELECT
                COALESCE(m.username, 'Desconocido') AS sellerName,
                COALESCE(SUM(m.amount), 0) AS totalAmount
            FROM credit_movements m
            WHERE m.store_id = :storeId AND m.type = 'PAYMENT'
                AND COALESCE(m.payment_method, 'CASH') = 'CASH'
                AND m.created_at >= :from AND m.created_at <= :to
            GROUP BY m.username
            ORDER BY totalAmount DESC
            """;

        return jdbcClient.sql(sql)
                .param("storeId", storeId)
                .param("from", from)
                .param("to", to)
                .query(SellerSaleProjection.class)
                .list();
    }
}
