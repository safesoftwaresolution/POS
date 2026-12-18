package com.sciencebot.pos.cashregister.internal.controllers;

import com.sciencebot.pos.cashregister.CashMovementCommand;
import com.sciencebot.pos.cashregister.CashMovementDto;
import com.sciencebot.pos.cashregister.*;
import com.sciencebot.pos.config.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/cash-sessions")
@Tag(name = "💵 Caja", description = "Turnos de caja por usuario, con arqueo y consolidado del local")
class CashRegisterController {

    private static final String ALL_ROLES = "hasAnyRole('ADMINISTRATOR', 'SUPERVISOR', 'SELLER')";
    private static final String MANAGERS = "hasAnyRole('ADMINISTRATOR', 'SUPERVISOR')";

    private final CashRegisterFacade cashRegister;

    CashRegisterController(CashRegisterFacade cashRegister) {
        this.cashRegister = cashRegister;
    }

    @GetMapping("/access")
    @PreAuthorize(ALL_ROLES)
    @Operation(summary = "Si esta tienda exige caja abierta para vender")
    ResponseEntity<CashRegisterAccessDto> access() {
        return ResponseEntity.ok(cashRegister.getAccess(TenantContext.getStoreId()));
    }

    @PostMapping("/open")
    @PreAuthorize(ALL_ROLES)
    @Operation(summary = "Abrir mi caja con el fondo inicial")
    ResponseEntity<CashSessionDto> open(@RequestBody OpenCashSessionCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(cashRegister.open(command));
    }

    @GetMapping("/current")
    @PreAuthorize(ALL_ROLES)
    @Operation(summary = "Mi caja abierta, con lo que va en este momento")
    ResponseEntity<CashSessionDto> current() {
        return cashRegister.current().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/current/movements")
    @PreAuthorize(ALL_ROLES)
    ResponseEntity<CashSessionDto> addMovement(@RequestBody CashMovementCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(cashRegister.addMovement(command));
    }

    @GetMapping("/{id}/movements")
    @PreAuthorize(ALL_ROLES)
    java.util.List<CashMovementDto> movements(@PathVariable Long id) {
        return cashRegister.movements(id);
    }

    @GetMapping("/{id}/closing-report")
    @PreAuthorize(ALL_ROLES)
    @Operation(summary = "Lo que imprime la tirilla de cierre de un turno")
    CashClosingReportDto closingReport(@PathVariable Long id) {
        return cashRegister.closingReport(id);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize(ALL_ROLES)
    @Operation(summary = "Cerrar mi caja con el efectivo contado")
    CashSessionDto close(@PathVariable Long id, @RequestBody CloseCashSessionCommand command) {
        return cashRegister.close(id, command);
    }

    @PostMapping("/{id}/force-close")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Cerrar la caja que otro usuario dejó abierta")
    CashSessionDto forceClose(@PathVariable Long id, @RequestBody CloseCashSessionCommand command) {
        return cashRegister.forceClose(id, command);
    }

    @GetMapping
    @PreAuthorize(ALL_ROLES)
    @Operation(summary = "Turnos de caja (el vendedor solo ve los suyos)")
    Page<CashSessionDto> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateTo,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) CashSessionStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return cashRegister.list(dateFrom, dateTo, userId, status, pageable);
    }

    @GetMapping("/summary")
    @PreAuthorize(MANAGERS)
    @Operation(summary = "Consolidado de los turnos del local en un período")
    CashSummaryDto summary(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateFrom,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateTo) {
        return cashRegister.summary(dateFrom, dateTo);
    }

    @GetMapping("/{id}")
    @PreAuthorize(ALL_ROLES)
    @Operation(summary = "Detalle de un turno")
    CashSessionDto get(@PathVariable Long id) {
        return cashRegister.getById(id);
    }
}
