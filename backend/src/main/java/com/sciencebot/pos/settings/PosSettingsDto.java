package com.sciencebot.pos.settings;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Preferencias del punto de venta del local")
public record PosSettingsDto(
        @NotNull(message = "Indica si el punto de venta muestra imágenes")
        @Schema(description = "Si las tarjetas de producto del punto de venta muestran el recuadro de imagen", example = "true")
        Boolean showProductImages,
        @jakarta.validation.constraints.DecimalMin("0") @jakarta.validation.constraints.DecimalMax("100")
        @Schema(description = "Máximo descuento que puede dar un vendedor, en porcentaje. Si no se envía, no cambia.", example = "5")
        java.math.BigDecimal maxSellerDiscountPercent
) {
    public PosSettingsDto(Boolean showProductImages) {
        this(showProductImages, null);
    }
}
