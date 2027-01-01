package com.sciencebot.pos.reports.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.reports.*;
import com.sciencebot.pos.reports.internal.repositories.ReportDao;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.SalesTotalsProjection;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.SellerSaleProjection;
import com.sciencebot.pos.reports.internal.repositories.ReportProjections.SupplierPurchaseProjection;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional(readOnly = true)
public class ReportServiceImpl implements ReportService {

    private static final int DEFAULT_REPORT_DAYS = 30;
    private static final int DEFAULT_TOP_PRODUCTS_LIMIT = 10;
    private static final int DEFAULT_EXPIRING_DAYS = 30;
    private static final int MAX_EXPIRING_DAYS = 365;
    private static final int MAX_EXPIRING_ROWS = 500;
    private static final int MAX_DAILY_REPORT_DAYS = 366;

    private final ReportDao reportDao;
    private final ExpiringReportPdfRenderer expiringPdf = new ExpiringReportPdfRenderer();

    public ReportServiceImpl(ReportDao reportDao) {
        this.reportDao = reportDao;
    }

    @Override
    public SalesReportDto getSalesReport(LocalDateTime dateFrom, LocalDateTime dateTo) {
        LocalDateTime from = (dateFrom != null) ? dateFrom : LocalDateTime.now().minusDays(DEFAULT_REPORT_DAYS);
        LocalDateTime to = (dateTo != null) ? dateTo : LocalDateTime.now();
        Long storeId = requireCurrentStoreId();

        SalesTotalsProjection totals = reportDao.findSalesTotals(storeId, from, to);
        List<SellerSaleProjection> sellerSales = reportDao.findSalesBySeller(storeId, from, to);

        Map<String, BigDecimal> salesBySeller = new LinkedHashMap<>();
        for (SellerSaleProjection sale : sellerSales) {
            salesBySeller.put(sale.sellerName(), sale.totalAmount());
        }

        return new SalesReportDto(from, to, totals.totalSold(), totals.transactionCount(), salesBySeller);
    }

    @Override
    public List<SalesHeatmapCellDto> getSalesHeatmap(LocalDateTime dateFrom, LocalDateTime dateTo) {
        LocalDateTime from = (dateFrom != null) ? dateFrom : LocalDateTime.now().minusDays(DEFAULT_REPORT_DAYS);
        LocalDateTime to = (dateTo != null) ? dateTo : LocalDateTime.now();
        return reportDao.findSalesHeatmap(requireCurrentStoreId(), from, to);
    }

    @Override
    public List<TopProductDto> getTopProductsReport(LocalDateTime dateFrom, LocalDateTime dateTo, int limit) {
        LocalDateTime from = (dateFrom != null) ? dateFrom : LocalDateTime.now().minusDays(DEFAULT_REPORT_DAYS);
        LocalDateTime to = (dateTo != null) ? dateTo : LocalDateTime.now();
        int maxResults = (limit > 0) ? limit : DEFAULT_TOP_PRODUCTS_LIMIT;

        return reportDao.findTopSellingProducts(requireCurrentStoreId(), from, to, maxResults);
    }

    @Override
    public List<TrackedProductRevenueDto> getTrackedProductsRevenue(LocalDateTime dateFrom, LocalDateTime dateTo) {
        LocalDateTime from = (dateFrom != null) ? dateFrom : LocalDateTime.now().minusDays(DEFAULT_REPORT_DAYS);
        LocalDateTime to = (dateTo != null) ? dateTo : LocalDateTime.now();
        return reportDao.findTrackedProductsRevenue(requireCurrentStoreId(), from, to);
    }

    @Override
    public List<StockReportDto> getStockReport(Boolean belowMinStock) {
        return reportDao.findStockReport(requireCurrentStoreId(), belowMinStock);
    }

    @Override
    public List<ExpiringProductDto> getExpiringProductsReport(Integer days) {
        int window = expiringWindow(days);
        LocalDate today = LocalDate.now();

        return reportDao.findExpiringProducts(requireCurrentStoreId(), today.plusDays(window), MAX_EXPIRING_ROWS).stream()
                .map(row -> {
                    long daysToExpire = ChronoUnit.DAYS.between(today, row.expirationDate());
                    String status = daysToExpire < 0 ? "EXPIRED" : daysToExpire == 0 ? "TODAY" : "EXPIRING";
                    return new ExpiringProductDto(row.productId(), row.productName(), row.internalCode(),
                            row.lotId(), row.lotCode(), row.expirationDate(), daysToExpire, row.lotRemaining(),
                            row.quantityAvailable(), status);
                })
                .toList();
    }

    @Override
    public byte[] getExpiringProductsReportPdf(Integer days) {
        return expiringPdf.render(getExpiringProductsReport(days), expiringWindow(days), LocalDate.now());
    }

    private static int expiringWindow(Integer days) {
        return (days == null) ? DEFAULT_EXPIRING_DAYS : Math.min(Math.max(days, 1), MAX_EXPIRING_DAYS);
    }

    @Override
    public List<ProfitabilityReportDto> getProfitabilityReport(LocalDateTime dateFrom, LocalDateTime dateTo) {
        LocalDateTime from = (dateFrom != null) ? dateFrom : LocalDateTime.now().minusDays(DEFAULT_REPORT_DAYS);
        LocalDateTime to = (dateTo != null) ? dateTo : LocalDateTime.now();

        return reportDao.findProfitabilityReport(requireCurrentStoreId(), from, to);
    }

    @Override
    public PurchasesReportDto getPurchasesReport(LocalDateTime dateFrom, LocalDateTime dateTo) {
        LocalDateTime from = (dateFrom != null) ? dateFrom : LocalDateTime.now().minusDays(DEFAULT_REPORT_DAYS);
        LocalDateTime to = (dateTo != null) ? dateTo : LocalDateTime.now();
        Long storeId = requireCurrentStoreId();

        BigDecimal totalInverted = reportDao.findPurchasesTotal(storeId, from, to);
        List<SupplierPurchaseProjection> supplierPurchases = reportDao.findPurchasesBySupplier(storeId, from, to);

        Map<String, BigDecimal> purchasesBySupplier = new LinkedHashMap<>();
        for (SupplierPurchaseProjection purchase : supplierPurchases) {
            purchasesBySupplier.put(purchase.supplierName(), purchase.totalAmount());
        }

        return new PurchasesReportDto(from, to, totalInverted, purchasesBySupplier);
    }

    @Override
    public CashClosingReportDto getCashClosingReport(LocalDateTime dateFrom, LocalDateTime dateTo) {
        LocalDateTime from = (dateFrom != null) ? dateFrom : LocalDateTime.now().minusDays(DEFAULT_REPORT_DAYS);
        LocalDateTime to = (dateTo != null) ? dateTo : LocalDateTime.now();
        Long storeId = requireCurrentStoreId();

        Map<String, BigDecimal> totalByPaymentMethod = new LinkedHashMap<>();
        for (var row : reportDao.findSalesTotalsByPaymentMethod(storeId, from, to)) {
            totalByPaymentMethod.put(row.paymentMethod(), row.totalAmount());
        }

        Map<String, BigDecimal> cashBySeller = new LinkedHashMap<>();
        for (SellerSaleProjection row : reportDao.findCashSalesBySeller(storeId, from, to)) {
            cashBySeller.put(row.sellerName(), row.totalAmount());
        }

        // Los abonos de fiado cobrados en efectivo también entran a la caja
        for (SellerSaleProjection row : reportDao.findCashCreditPaymentsBySeller(storeId, from, to)) {
            cashBySeller.merge(row.sellerName(), row.totalAmount(), BigDecimal::add);
        }

        Map<String, BigDecimal> creditPaymentsByMethod = new LinkedHashMap<>();
        for (var row : reportDao.findCreditPaymentsByMethod(storeId, from, to)) {
            creditPaymentsByMethod.put(row.paymentMethod(), row.totalAmount());
        }

        BigDecimal expectedCash = totalByPaymentMethod.getOrDefault("CASH", BigDecimal.ZERO)
                .add(creditPaymentsByMethod.getOrDefault("CASH", BigDecimal.ZERO));

        return new CashClosingReportDto(from, to, totalByPaymentMethod, expectedCash, cashBySeller, creditPaymentsByMethod);
    }

    @Override
    public DailySalesReportDto getDailySalesReport(LocalDate dateFrom, LocalDate dateTo) {
        if (dateFrom.isAfter(dateTo)) {
            throw new IllegalArgumentException("La fecha inicial no puede ser posterior a la final");
        }
        if (dateFrom.plusDays(MAX_DAILY_REPORT_DAYS).isBefore(dateTo.plusDays(1))) {
            throw new IllegalArgumentException("El consolidado admite como máximo " + MAX_DAILY_REPORT_DAYS + " días");
        }
        Long storeId = requireCurrentStoreId();
        LocalDateTime from = dateFrom.atStartOfDay();
        LocalDateTime to = dateTo.atTime(23, 59, 59, 999_999_000);

        Map<LocalDate, ReportProjections.DailyAmountProjection> sales = new java.util.TreeMap<>();
        reportDao.findSalesByDay(storeId, from, to).forEach(row -> sales.put(row.day(), row));
        Map<LocalDate, BigDecimal> returns = new java.util.TreeMap<>();
        reportDao.findReturnsByDay(storeId, from, to).forEach(row -> returns.put(row.day(), row.totalAmount()));

        java.util.SortedSet<LocalDate> dates = new java.util.TreeSet<>(sales.keySet());
        dates.addAll(returns.keySet());
        List<DailySalesDto> days = dates.stream().map(date -> {
            var sale = sales.get(date);
            BigDecimal sold = sale == null ? BigDecimal.ZERO : sale.totalAmount();
            BigDecimal returned = returns.getOrDefault(date, BigDecimal.ZERO);
            return new DailySalesDto(date, sale == null ? 0 : sale.entryCount(), sold, returned, sold.subtract(returned));
        }).toList();

        Map<String, BigDecimal> byMethod = new LinkedHashMap<>();
        reportDao.findSalesTotalsByPaymentMethod(storeId, from, to)
                .forEach(row -> byMethod.put(row.paymentMethod(), row.totalAmount()));

        BigDecimal sold = days.stream().map(DailySalesDto::totalSold).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal returned = days.stream().map(DailySalesDto::totalReturned).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DailySalesReportDto(dateFrom, dateTo, days.stream().mapToLong(DailySalesDto::salesCount).sum(),
                sold, returned, sold.subtract(returned), byMethod, days);
    }

    private static Long requireCurrentStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
