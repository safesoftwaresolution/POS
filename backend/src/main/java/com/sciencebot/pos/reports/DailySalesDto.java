package com.sciencebot.pos.reports;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One day of the daily sales summary. Returns count on the day they were made. */
public record DailySalesDto(LocalDate date, long salesCount, BigDecimal totalSold, BigDecimal totalReturned,
                            BigDecimal netTotal) {}
