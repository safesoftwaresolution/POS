package com.sciencebot.pos.voicesales.internal.controllers;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.voicesales.VoiceAssistantAccessFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** Not conditional, so the POS can ask before offering the assistant instead of discovering a 404. */
@RestController
@RequestMapping("/api/v1/voice-sales")
@Tag(name = "🎙️ Asistente de caja")
class VoiceAvailabilityController {

    private final VoiceAssistantAccessFacade access;

    VoiceAvailabilityController(VoiceAssistantAccessFacade access) {
        this.access = access;
    }

    @GetMapping("/availability")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR','SUPERVISOR','SELLER')")
    @Operation(summary = "Si el local actual puede usar el asistente de caja")
    Map<String, Boolean> availability() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            return Map.of("enabled", false);
        }
        var state = access.get(storeId);
        return Map.of("enabled", state.enabled() && state.serverEnabled());
    }
}
