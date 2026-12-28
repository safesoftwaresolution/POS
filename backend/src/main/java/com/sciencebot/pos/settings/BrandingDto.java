package com.sciencebot.pos.settings;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Identidad visible del negocio (nombre, NIT y logo), disponible para cualquier usuario del local")
public record BrandingDto(
        @Schema(description = "Nombre comercial", example = "Tienda Don Pepe")
        String businessName,
        @Schema(description = "URL pública del logo; nula si no se ha subido uno")
        String logoUrl,
        @Schema(description = "NIT o RUT que se imprime en el tiquete; nulo si no está configurado", example = "900987654-1")
        String taxId,
        @Schema(description = "Dirección que se imprime en el tiquete; nula si no está configurada", example = "Calle 1 # 2-3")
        String address,
        @Schema(description = "Teléfono que se imprime en el tiquete; nulo si no está configurado", example = "3001112233")
        String phone,
        @Schema(description = "Texto al pie del tiquete; nulo si el local no lo configuró (se imprime el agradecimiento por defecto)")
        String ticketFooter
) {
    public BrandingDto(String businessName, String logoUrl, String taxId, String address, String phone) {
        this(businessName, logoUrl, taxId, address, phone, null);
    }

    private static final String PLACEHOLDER = "Por definir";

    /** Dirección y teléfono vienen con "Por definir" mientras el local no los configura: eso no se imprime. */
    public static BrandingDto of(SettingsDto settings) {
        return new BrandingDto(settings.businessName(), settings.logoUrl(), settings.taxId(),
                real(settings.address()), real(settings.phone()), real(settings.ticketFooter()));
    }

    private static String real(String value) {
        return value == null || value.isBlank() || PLACEHOLDER.equalsIgnoreCase(value.trim()) ? null : value.trim();
    }
}
