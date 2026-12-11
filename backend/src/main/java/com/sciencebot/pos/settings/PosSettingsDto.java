package com.sciencebot.pos.settings;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Preferencias del punto de venta del local")
public record PosSettingsDto(
        @NotNull(message = "Indica si el punto de venta muestra imágenes")
        @Schema(description = "Si las tarjetas de producto del punto de venta muestran el recuadro de imagen", example = "true")
        Boolean showProductImages
) {}
