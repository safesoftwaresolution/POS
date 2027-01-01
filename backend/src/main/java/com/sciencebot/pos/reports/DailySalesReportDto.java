package com.sciencebot.pos.reports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Consolidated sales of a date range: totals, payment methods and one row per day with movement. */
public record DailySalesReportDto(LocalDate dateFrom, LocalDate dateTo, long salesCount, BigDecimal totalSold,
                                  BigDecimal totalReturned, BigDecimal netTotal,
                                  Map<String, BigDecimal> totalByPaymentMethod, List<DailySalesDto> days) {}
