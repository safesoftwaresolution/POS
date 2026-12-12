package com.sciencebot.pos.voicesales.internal.controllers;

import com.sciencebot.pos.voicesales.VoiceAssistantAccessDto;
import com.sciencebot.pos.voicesales.VoiceAssistantAccessFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/backoffice/stores/{storeId}/voice-assistant")
@Tag(name = "🎙️ Asistente de caja", description = "Activación del asistente por local")
class VoiceAssistantAccessController {

    /** Boxed on purpose: a missing or misspelled field must not silently turn the assistant off. */
    record Update(Boolean enabled) {}

    private final VoiceAssistantAccessFacade access;

    VoiceAssistantAccessController(VoiceAssistantAccessFacade access) {
        this.access = access;
    }

    @GetMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Si el local puede usar el asistente de caja")
    VoiceAssistantAccessDto get(@PathVariable Long storeId) {
        return access.get(storeId);
    }

    @PutMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Activar o desactivar el asistente de caja de un local")
    VoiceAssistantAccessDto set(@PathVariable Long storeId, @RequestBody Update update) {
        if (update.enabled() == null) {
            throw new IllegalArgumentException("Indica si el asistente queda activado (enabled)");
        }
        return access.set(storeId, update.enabled());
    }
}
