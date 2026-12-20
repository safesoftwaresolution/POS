package com.sciencebot.pos.reports;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Cuántas veces se vendió un producto seguido en una presentación (pack) o suelto")
public record TrackedProductPresentationDto(
        @Schema(description = "Nombre de la presentación; null es la unidad suelta del producto", example = "Caja x20")
        String name,
        @Schema(description = "Presentaciones vendidas menos las devueltas (unidades si es suelto)", example = "3")
        long quantity
) {}
