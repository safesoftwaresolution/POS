package com.sciencebot.pos.settings;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Identidad visible del negocio (nombre, NIT y logo), disponible para cualquier usuario del local")
public record BrandingDto(
        @Schema(description = "Nombre comercial", example = "Tienda Don Pepe")
        String businessName,
        @Schema(description = "URL pública del logo; nula si no se ha subido uno")
        String logoUrl,
        @Schema(description = "NIT o RUT que se imprime en el tiquete; nulo si no está configurado", example = "900987654-1")
        String taxId
) {}
