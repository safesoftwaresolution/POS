package com.sciencebot.pos.sales.internal.controllers;

import com.sciencebot.pos.sales.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sales")
@Tag(name = "💰 Ventas", description = "Registro y consulta de transacciones de venta")
public class SaleCorrectionController {

    private final SaleCorrectionFacade corrections;

    public SaleCorrectionController(SaleCorrectionFacade corrections) {
        this.corrections = corrections;
    }

    @PostMapping("/{id}/corrections")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR', 'SELLER')")
    @Operation(summary = "Solicitar la revisión de una venta",
            description = "Pide cambiar el método de pago, el cliente o anular la venta. No cambia nada hasta que se apruebe.")
    public ResponseEntity<SaleCorrectionDto> request(@PathVariable Long id,
                                                     @Valid @RequestBody RequestSaleCorrectionCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(corrections.request(id, command));
    }

    @GetMapping("/corrections")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Listar solicitudes de revisión")
    public Page<SaleCorrectionDto> list(@RequestParam(required = false) SaleCorrectionStatus status,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return corrections.list(status, PageRequest.of(page, size));
    }

    @PostMapping("/corrections/{id}/approve")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Aprobar y aplicar una solicitud")
    public SaleCorrectionDto approve(@PathVariable Long id, @Valid @RequestBody ReviewSaleCorrectionCommand command) {
        return corrections.approve(id, command);
    }

    @PostMapping("/corrections/{id}/reject")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Rechazar una solicitud")
    public SaleCorrectionDto reject(@PathVariable Long id, @Valid @RequestBody ReviewSaleCorrectionCommand command) {
        return corrections.reject(id, command);
    }
}
