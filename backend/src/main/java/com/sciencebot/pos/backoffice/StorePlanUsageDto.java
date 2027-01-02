package com.sciencebot.pos.backoffice;

/** Plan de un local y cuántos usuarios activos usa frente a su tope (administrador incluido). */
public record StorePlanUsageDto(
    Long storeId,
    String storeName,
    String planCode,
    String planName,
    int maxActiveUsers,
    long activeUsers,
    /** Main store when this one is a branch (plan and cap are its); null otherwise. */
    Long mainStoreId,
    String mainStoreName
) {}
