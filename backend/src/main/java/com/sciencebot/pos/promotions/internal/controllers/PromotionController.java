package com.sciencebot.pos.promotions.internal.controllers;

import com.sciencebot.pos.promotions.ProductPromotionDto;
import com.sciencebot.pos.promotions.SaveProductPromotionCommand;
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

import java.util.List;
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

    @GetMapping("/products")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Listar promociones de producto",
            description = "Promociones de precio fijo ligadas a un producto o presentación, vigentes o no.")
    public ResponseEntity<List<ProductPromotionDto>> listProductPromotions() {
        return ResponseEntity.ok(promotionFacade.listProductPromotions());
    }

    @GetMapping("/products/pos")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR', 'SELLER')")
    @Operation(summary = "Promociones de producto para la pantalla de ventas",
            description = "Solo las vigentes hoy; ninguna si el interruptor del local está apagado.")
    public ResponseEntity<List<ProductPromotionDto>> listProductPromotionsForPos() {
        return ResponseEntity.ok(promotionFacade.listProductPromotionsForPos());
    }

    @PostMapping("/products")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Crear una promoción de producto",
            description = "Precio fijo para un producto o una de sus presentaciones, desde un día y por N días. Queda en auditoría.")
    public ResponseEntity<ProductPromotionDto> createProductPromotion(@RequestBody SaveProductPromotionCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(promotionFacade.createProductPromotion(command));
    }

    @PutMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Editar una promoción de producto", description = "Las ventas ya hechas no cambian. Queda en auditoría.")
    public ResponseEntity<ProductPromotionDto> updateProductPromotion(@PathVariable Long id,
                                                                      @RequestBody SaveProductPromotionCommand command) {
        return ResponseEntity.ok(promotionFacade.updateProductPromotion(id, command));
    }

    @DeleteMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Eliminar una promoción de producto",
            description = "Las ventas ya hechas conservan el nombre y los precios en su línea. Queda en auditoría.")
    public ResponseEntity<Void> deleteProductPromotion(@PathVariable Long id) {
        promotionFacade.deleteProductPromotion(id);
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
