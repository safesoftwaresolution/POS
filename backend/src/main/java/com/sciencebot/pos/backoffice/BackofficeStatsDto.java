package com.sciencebot.pos.backoffice;

import java.math.BigDecimal;
import java.util.List;

/** Panorama general de la plataforma para el SUPER_ADMIN: indicadores, distribuciones y series diarias. */
public record BackofficeStatsDto(
    Kpis kpis,
    List<CountItem> storesByStatus,
    List<CountItem> storesByPlan,
    List<CountItem> usersByRole,
    List<CountItem> invoicesByStatus,
    /** Locales creados por día, de los últimos 30 días incluido hoy (los días sin datos vienen en 0). */
    List<DayPoint> newStoresByDay,
    /** Ventas de todos los locales por día, de los últimos 30 días incluido hoy (cantidad e importe). */
    List<DayPoint> salesByDay,
    /** Locales con más ventas hoy. */
    List<TopStore> topStoresBySales
) {

    public record Kpis(
        long totalStores,
        long activeStores,
        long activeUsers,
        long newStoresToday,
        long salesToday,
        BigDecimal salesAmountToday,
        long storesWithSalesToday,
        long storesAtUserLimit
    ) {}

    public record CountItem(String key, long count) {}

    /** {@code day} en formato {@code yyyy-MM-dd}. */
    public record DayPoint(String day, long count, BigDecimal amount) {}

    public record TopStore(Long storeId, String name, long sales, BigDecimal amount) {}
}
