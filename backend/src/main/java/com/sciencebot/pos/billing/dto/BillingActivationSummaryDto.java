package com.sciencebot.pos.billing.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Lo mínimo que el POS necesita para ofrecer la factura electrónica al cobrar: si el local puede facturar ahora, en
 * qué entorno (en SANDBOX las facturas son de prueba y no tienen validez legal) y si el plan aún tiene documentos.
 */
@Schema(description = "Si el local puede emitir facturas electrónicas ahora y en qué entorno")
public record BillingActivationSummaryDto(
        @Schema(description = "true solo si la facturación electrónica del local está ACTIVE")
        boolean active,
        @Schema(description = "SANDBOX = facturas de prueba sin validez legal; PRODUCTION = facturas reales ante la DIAN")
        BillingEnvironment environment,
        @Schema(description = "true si el plan agotó sus documentos del año en PRODUCTION: no se puede emitir factura electrónica")
        boolean documentQuotaExhausted,
        @Schema(description = "true si no se puede emitir en PRODUCTION porque el plan no incluye facturación electrónica ni tiene documentos extra")
        boolean invoicingNotIncluded,
        @Schema(description = "Documentos que le quedan al plan en el año; null si no hay límite o no aplica (SANDBOX o inactiva)")
        Integer documentsRemaining
) {

    public static BillingActivationSummaryDto of(BillingActivationDto activation) {
        return new BillingActivationSummaryDto(activation.status() == BillingActivationStatus.ACTIVE,
                activation.environment(), false, false, null);
    }

    /** With the plan's quota: it only limits real (PRODUCTION) invoices of an active store. */
    public static BillingActivationSummaryDto of(BillingActivationDto activation, DocumentQuotaDto quota) {
        BillingActivationSummaryDto base = of(activation);
        if (!base.active() || base.environment() != BillingEnvironment.PRODUCTION || quota == null) {
            return base;
        }
        return new BillingActivationSummaryDto(true, base.environment(), quota.exhausted(),
                quota.invoicingNotIncluded(), quota.remainingDocuments());
    }
}
