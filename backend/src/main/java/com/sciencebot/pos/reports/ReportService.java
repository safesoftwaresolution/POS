package com.sciencebot.pos.reports;

import java.time.LocalDateTime;
import java.util.List;

public interface ReportService {
    SalesReportDto getSalesReport(LocalDateTime dateFrom, LocalDateTime dateTo);
    /** Ventas agrupadas por día de la semana y hora (solo las franjas con ventas); sin fechas, los últimos 30 días. */
    List<SalesHeatmapCellDto> getSalesHeatmap(LocalDateTime dateFrom, LocalDateTime dateTo);
    List<TopProductDto> getTopProductsReport(LocalDateTime dateFrom, LocalDateTime dateTo, int limit);
    /** Cuánto generó cada producto que el administrador marcó en Productos; sin fechas, los últimos 30 días. */
    List<TrackedProductRevenueDto> getTrackedProductsRevenue(LocalDateTime dateFrom, LocalDateTime dateTo);
    List<StockReportDto> getStockReport(Boolean belowMinStock);
    /** Productos vencidos y los que vencen dentro de {@code days} días (por defecto 30, entre 1 y 365). */
    List<ExpiringProductDto> getExpiringProductsReport(Integer days);
    /** El mismo informe de vencimientos como PDF listo para descargar. */
    byte[] getExpiringProductsReportPdf(Integer days);
    List<ProfitabilityReportDto> getProfitabilityReport(LocalDateTime dateFrom, LocalDateTime dateTo);
    PurchasesReportDto getPurchasesReport(LocalDateTime dateFrom, LocalDateTime dateTo);
    CashClosingReportDto getCashClosingReport(LocalDateTime dateFrom, LocalDateTime dateTo);
    /** Consolidated sales from {@code dateFrom} to {@code dateTo}, both included (at most 366 days). */
    DailySalesReportDto getDailySalesReport(java.time.LocalDate dateFrom, java.time.LocalDate dateTo);
}
