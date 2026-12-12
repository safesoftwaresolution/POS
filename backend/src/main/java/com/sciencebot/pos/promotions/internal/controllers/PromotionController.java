package com.sciencebot.pos.promotions.internal.controllers;

import com.sciencebot.pos.promotions.PromotionCatalogDto;
import com.sciencebot.pos.promotions.PromotionDto;
import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.promotions.SavePromotionCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/promotions")
@Tag(name = "🏷️ Promociones", description = "Promociones de monto fijo sobre el total del tiquete")
public class PromotionController {

    private final PromotionFacade promotionFacade;

    public PromotionController(PromotionFacade promotionFacade) {
        this.promotionFacade = promotionFacade;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Listar promociones", description = "El interruptor del local y todas sus promociones, por nombre.")
    public ResponseEntity<PromotionCatalogDto> list() {
        return ResponseEntity.ok(promotionFacade.list());
    }

    @GetMapping("/pos")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR', 'SELLER')")
    @Operation(summary = "Promociones para la pantalla de ventas",
            description = "Las promociones del local, o ninguna si el interruptor está apagado.")
    public ResponseEntity<PromotionCatalogDto> listForPos() {
        return ResponseEntity.ok(promotionFacade.listForPos());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Crear una promoción",
            description = "Nombre único en el local (máximo 60 caracteres) y valor en pesos mayor que cero.")
    public ResponseEntity<PromotionDto> create(@RequestBody SavePromotionCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(promotionFacade.create(command));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Editar una promoción", description = "Las ventas ya hechas no cambian.")
    public ResponseEntity<PromotionDto> update(@PathVariable Long id, @RequestBody SavePromotionCommand command) {
        return ResponseEntity.ok(promotionFacade.update(id, command));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Eliminar una promoción", description = "Las ventas ya hechas conservan su descuento.")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        promotionFacade.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/enabled")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Encender o apagar las promociones del local",
            description = "Cuerpo: `{ \"enabled\": true|false }`. Apagadas, el punto de venta no las muestra ni las acepta.")
    public ResponseEntity<Void> setEnabled(@RequestBody Map<String, Boolean> body) {
        promotionFacade.setEnabled(Boolean.TRUE.equals(body.get("enabled")));
        return ResponseEntity.noContent().build();
    }
}
