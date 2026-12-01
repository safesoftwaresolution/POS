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
    /** Documentos electrónicos incluidos por año; null si no hay cupo definido. Solo catálogo: no limita la facturación. */
    Integer includedDocumentsPerYear,
    /** Si el plan incluye facturación electrónica. Solo catálogo: no habilita ni bloquea la emisión. */
    boolean billingIncluded,
    /** Paquetes adicionales de documentos, de menor a mayor cantidad; vacío si no hay, nunca null. */
    List<PlanExtraPackDto> extraPacks
) {}
