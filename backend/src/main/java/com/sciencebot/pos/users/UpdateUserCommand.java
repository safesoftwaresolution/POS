package com.sciencebot.pos.users;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Datos actualizables de un usuario existente")
public record UpdateUserCommand(
    @NotBlank @Size(max = 150)
    @Schema(description = "Nuevo nombre completo", example = "Carlos Martínez Pérez")
    String fullName,
    @Email @Size(max = 150)
    @Schema(description = "Nuevo correo electrónico; vacío lo deja sin correo", example = "carlos.nuevo@empresa.com")
    String email,
    @NotBlank
    @Schema(description = "Nuevo rol: ADMINISTRATOR, SUPERVISOR o SELLER",
            example = "SUPERVISOR", allowableValues = {"ADMINISTRATOR", "SUPERVISOR", "SELLER"})
    String role,
    @Schema(description = "Tipo de documento. Omitido junto con el numero: no cambia; ambos vacios: se borra.", example = "CC")
    String documentType,
    @Schema(description = "Numero de documento", example = "1020304050")
    String documentNumber
) {
    /** Cambio que deja el documento como esta. */
    public UpdateUserCommand(String fullName, String email, String role) {
        this(fullName, email, role, null, null);
    }
}
