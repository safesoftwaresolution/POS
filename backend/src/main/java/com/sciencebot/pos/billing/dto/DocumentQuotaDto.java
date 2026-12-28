package com.sciencebot.pos.billing.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

/** Yearly electronic-invoice quota of a store's plan, shared by every store of its business. */
@Schema(description = "Cupo anual de facturas electrónicas del plan del local (compartido por las sucursales del negocio)")
public record DocumentQuotaDto(
        @Schema(description = "Local dueño del plan: la sucursal principal del negocio o el propio local")
        Long planStoreId,
        @Schema(description = "Código del plan del que sale el cupo")
        String planCode,
        @Schema(description = "Si el plan incluye facturación electrónica")
        boolean billingIncluded,
        @Schema(description = "true si el plan no tiene un número de documentos definido: no hay límite")
        boolean unlimited,
        @Schema(description = "Documentos que incluye el plan al año; null si no hay límite")
        Integer includedDocuments,
        @Schema(description = "Documentos extra que la plataforma asignó para el año en curso")
        int extraDocuments,
        @Schema(description = "Facturas de producción que ya tomaron cupo en el año en curso")
        int usedDocuments,
        @Schema(description = "Documentos que quedan en el año en curso; null si no hay límite")
        Integer remainingDocuments,
        @Schema(description = "Inicio del año del cupo; null si la facturación del local nunca se activó")
        LocalDateTime periodStart,
        @Schema(description = "Fin (exclusivo) del año del cupo; null si la facturación del local nunca se activó")
        LocalDateTime periodEnd,
        @Schema(description = "Asignaciones de documentos extra del año en curso, de la más antigua a la más reciente")
        List<DocumentQuotaGrantDto> grants
) {

    /** No more invoices can be issued this quota year. */
    public boolean exhausted() {
        return !unlimited && remainingDocuments != null && remainingDocuments <= 0;
    }

    /** The plan has no electronic invoicing and the platform granted no documents this year: nothing "ran out". */
    public boolean invoicingNotIncluded() {
        return !billingIncluded && extraDocuments == 0;
    }
}
