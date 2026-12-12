package com.sciencebot.pos.combos.internal.controllers;

import com.sciencebot.pos.combos.ComboDto;
import com.sciencebot.pos.combos.ComboFacade;
import com.sciencebot.pos.combos.SaveComboCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/combos")
@Tag(name = "🍱 Combos", description = "Combos de productos y presentaciones con precio propio")
public class ComboController {

    private final ComboFacade comboFacade;

    public ComboController(ComboFacade comboFacade) {
        this.comboFacade = comboFacade;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Listar combos", description = "Todos los combos del local, activos e inactivos, por nombre.")
    public ResponseEntity<List<ComboDto>> list() {
        return ResponseEntity.ok(comboFacade.list());
    }

    @GetMapping("/pos")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR', 'SELLER')")
    @Operation(summary = "Combos para la pantalla de ventas",
            description = "Solo los combos activos cuyos productos y presentaciones están activos.")
    public ResponseEntity<List<ComboDto>> listForPos() {
        return ResponseEntity.ok(comboFacade.listForPos());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Ver un combo")
    public ResponseEntity<ComboDto> get(@PathVariable Long id) {
        return ResponseEntity.ok(comboFacade.getById(id)
                .orElseThrow(() -> new EntityNotFoundException("Combo no encontrado con ID: " + id)));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Crear un combo",
            description = "Productos o presentaciones activos del local, sin repetir, con su cantidad. Precio mayor que cero; "
                    + "IVA 0, 5 o 19 (si se omite, el más alto de sus productos).")
    public ResponseEntity<ComboDto> create(@RequestBody SaveComboCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(comboFacade.create(command));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Editar un combo", description = "Reemplaza nombre, precio, IVA y componentes. Las ventas ya hechas no cambian.")
    public ResponseEntity<ComboDto> update(@PathVariable Long id, @RequestBody SaveComboCommand command) {
        return ResponseEntity.ok(comboFacade.update(id, command));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Activar o desactivar un combo",
            description = "Cuerpo: `{ \"active\": true|false }`. Desactivar no altera las ventas ya hechas.")
    public ResponseEntity<Void> changeStatus(@PathVariable Long id, @RequestBody Map<String, Boolean> body) {
        comboFacade.changeStatus(id, Boolean.TRUE.equals(body.get("active")));
        return ResponseEntity.noContent().build();
    }
}
