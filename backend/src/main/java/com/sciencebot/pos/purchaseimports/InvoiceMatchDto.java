package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Sugerencias para revisar un borrador. No guarda nada")
public record InvoiceMatchDto(
        @Schema(description = "Proveedor elegido o sugerido; null si no hay uno claro")
        Long supplierId,
        @Schema(description = "Compra ya registrada con el mismo proveedor y número de factura; null si no hay")
        Long duplicatePurchaseId,
        @Schema(description = "Una entrada por descripción, en el mismo orden")
        List<Line> lines
) {
    public enum Source { REMEMBERED, EXACT_NAME }

    /**
     * @param productId  producto preseleccionado, o null si debe elegirlo la persona
     * @param candidates productos parecidos para elegir; nunca se preseleccionan
     */
    public record Line(Long productId, Source source, int unitsPerPackage, List<Candidate> candidates) {}

    public record Candidate(Long productId, String name) {}
}
