package com.sciencebot.pos.purchaseimports;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "Evidencia de una compra registrada desde fotos")
public record PurchaseInvoiceAuditDto(
        Long purchaseId,
        String confirmedBy,
        LocalDateTime confirmedAt,
        boolean costIncludesTax,
        @Schema(description = "JSON con lo que leyó la IA")
        String reading,
        @Schema(description = "JSON con lo que se confirmó")
        String confirmed,
        List<Photo> photos
) {
    public record Photo(int position, String sha256, String contentType, int sizeBytes) {}
}
