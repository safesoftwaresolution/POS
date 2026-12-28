package com.sciencebot.pos.products;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "Nuevo stock mínimo de un producto: con el stock igual o por debajo se avisa que hay que reabastecer")
public record UpdateMinStockCommand(
        @Schema(description = "Stock mínimo en unidades sueltas (0 o más)", example = "10")
        @NotNull(message = "El stock mínimo es obligatorio")
        @PositiveOrZero(message = "El stock mínimo no puede ser negativo")
        Integer minStock
) {}
