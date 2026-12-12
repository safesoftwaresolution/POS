package com.sciencebot.pos.voicesales;

import io.swagger.v3.oas.annotations.media.Schema;

public record VoiceAssistantAccessDto(
        @Schema(description = "Si el asistente de caja está activado para este local")
        boolean enabled,
        @Schema(description = "Si el asistente está encendido en el servidor; sin eso ningún local puede usarlo")
        boolean serverEnabled
) {}
