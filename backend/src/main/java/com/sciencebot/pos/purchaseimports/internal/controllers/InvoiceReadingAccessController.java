package com.sciencebot.pos.purchaseimports.internal.controllers;

import com.sciencebot.pos.purchaseimports.InvoiceReadingAccessDto;
import com.sciencebot.pos.purchaseimports.InvoiceReadingAccessFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/backoffice/stores/{storeId}/invoice-reading")
@Tag(name = "🧾 Compras", description = "Activación de la lectura de facturas por local")
class InvoiceReadingAccessController {

    /** Boxed on purpose: a missing or misspelled field must not silently turn the reading off. */
    record Update(Boolean enabled) {}

    private final InvoiceReadingAccessFacade access;

    InvoiceReadingAccessController(InvoiceReadingAccessFacade access) {
        this.access = access;
    }

    @GetMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Si el local puede leer facturas desde fotos")
    InvoiceReadingAccessDto get(@PathVariable Long storeId) {
        return access.get(storeId);
    }

    @PutMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Activar o desactivar la lectura de facturas de un local")
    InvoiceReadingAccessDto set(@PathVariable Long storeId, @RequestBody Update update) {
        if (update.enabled() == null) {
            throw new IllegalArgumentException("Indica si la lectura queda activada (enabled)");
        }
        return access.set(storeId, update.enabled());
    }
}
