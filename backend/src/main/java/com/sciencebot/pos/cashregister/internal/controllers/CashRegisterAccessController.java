package com.sciencebot.pos.cashregister.internal.controllers;

import com.sciencebot.pos.cashregister.CashRegisterAccessDto;
import com.sciencebot.pos.cashregister.CashRegisterFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/backoffice/stores/{storeId}/cash-register")
@Tag(name = "💵 Caja", description = "Activación de la caja obligatoria por local")
class CashRegisterAccessController {

    /** Boxed on purpose: a missing or misspelled field must not silently turn the requirement off. */
    record Update(Boolean required) {
    }

    private final CashRegisterFacade cashRegister;

    CashRegisterAccessController(CashRegisterFacade cashRegister) {
        this.cashRegister = cashRegister;
    }

    @GetMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Si el local exige caja abierta para vender")
    CashRegisterAccessDto get(@PathVariable Long storeId) {
        return cashRegister.getAccess(storeId);
    }

    @PutMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Exigir o no la caja abierta para vender en un local")
    CashRegisterAccessDto set(@PathVariable Long storeId, @RequestBody Update update) {
        if (update.required() == null) {
            throw new IllegalArgumentException("Indica si la caja es obligatoria (required)");
        }
        return cashRegister.setRequired(storeId, update.required());
    }
}
