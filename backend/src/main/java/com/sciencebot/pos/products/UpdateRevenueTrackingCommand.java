package com.sciencebot.pos.products;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Marca o desmarca un producto para ver en Ventas cuánto ha generado")
public record UpdateRevenueTrackingCommand(
        @Schema(description = "true para seguir el producto, false para dejar de seguirlo", example = "true")
        @NotNull(message = "Indica si el producto se sigue (tracked)")
        Boolean tracked
) {}
