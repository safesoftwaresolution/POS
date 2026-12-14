package com.sciencebot.pos.stores;

import java.math.BigDecimal;
import java.util.List;

public record PlanDto(
    String code,
    String name,
    int maxAdditionalUsers,
    /** Total de usuarios activos permitidos: el administrador más los adicionales. */
    int maxActiveUsers,
    /** Precio mensual en COP; null si aún no está definido. */
    BigDecimal monthlyPrice,
    /** Precio anual en COP; null si aún no está definido. */
    BigDecimal yearlyPrice,
    /** Documentos electrónicos incluidos por año; null = sin límite si el plan incluye facturación (RN-BILL-022). */
    Integer includedDocumentsPerYear,
    /** Si el plan incluye facturación electrónica; sin ella el cupo anual es 0 documentos (RN-BILL-022). */
    boolean billingIncluded,
    /** Paquetes adicionales de documentos, de menor a mayor cantidad; vacío si no hay, nunca null. */
    List<PlanExtraPackDto> extraPacks
) {}
