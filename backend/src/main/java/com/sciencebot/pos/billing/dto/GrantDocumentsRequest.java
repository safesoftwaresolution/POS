package com.sciencebot.pos.billing.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Extra documents the SUPER_ADMIN grants to a store's quota for the current quota year. */
public record GrantDocumentsRequest(
        @Schema(description = "Documentos extra para el año del cupo en curso", example = "60")
        @NotNull(message = "La cantidad de documentos es obligatoria")
        @Min(value = 1, message = "La cantidad de documentos debe estar entre 1 y 100000")
        @Max(value = 100000, message = "La cantidad de documentos debe estar entre 1 y 100000")
        Integer documents,
        @Schema(description = "Por qué se asignan (por ejemplo, el pago de un paquete)", example = "Paquete de 60 pagado")
        @NotBlank(message = "El motivo es obligatorio")
        @Size(max = 255, message = "El motivo no puede superar los 255 caracteres")
        String reason
) {
}
