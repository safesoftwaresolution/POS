package com.sciencebot.pos.backoffice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Lo que pasó un día en todos los locales: cuánto vendió cada local y cada persona. */
public record BackofficeActivityDto(
    LocalDate date,
    long salesCount,
    BigDecimal salesAmount,
    BigDecimal refundsAmount,
    /** Locales con alguna operación ese día, el que más vendió primero. */
    List<StoreActivity> stores
) {

    public record StoreActivity(
        Long storeId,
        String name,
        long salesCount,
        BigDecimal salesAmount,
        BigDecimal refundsAmount,
        List<UserActivity> users
    ) {}

    /** {@code actions} cuenta todas las operaciones de la persona ese día, las ventas incluidas. */
    public record UserActivity(
        Long userId,
        String fullName,
        String username,
        String role,
        long salesCount,
        BigDecimal salesAmount,
        BigDecimal refundsAmount,
        long actions
    ) {}
}
