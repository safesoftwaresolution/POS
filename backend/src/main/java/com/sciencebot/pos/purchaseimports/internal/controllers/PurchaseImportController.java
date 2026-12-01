package com.sciencebot.pos.purchaseimports.internal.controllers;

import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand;
import com.sciencebot.pos.purchaseimports.InvoiceCostsCommand;
import com.sciencebot.pos.purchaseimports.InvoiceCostsDto;
import com.sciencebot.pos.purchaseimports.PurchaseImportSettingsDto;
import com.sciencebot.pos.purchases.PurchaseDto;
import com.sciencebot.pos.purchaseimports.InvoiceMatchDto;
import com.sciencebot.pos.purchaseimports.MatchInvoiceCommand;
import com.sciencebot.pos.purchaseimports.InvoicePhoto;
import com.sciencebot.pos.purchaseimports.PurchaseImportFacade;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReaderException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/purchase-imports")
@ConditionalOnProperty(name = "purchase-imports.enabled", havingValue = "true")
@Tag(name = "🧾 Compras", description = "Lectura de facturas de proveedor desde fotos")
class PurchaseImportController {

    private final PurchaseImportFacade imports;

    PurchaseImportController(PurchaseImportFacade imports) {
        this.imports = imports;
    }

    @PostMapping(value = "/read", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Leer una factura desde fotos",
            description = "Hasta 4 fotos (JPG, PNG o WebP; 5 MB cada una y 9 MB en total) en el campo `photos`. "
                    + "Devuelve un borrador para revisar: no guarda nada ni cambia el inventario.")
    ResponseEntity<InvoiceDraftDto> read(@RequestParam("photos") List<MultipartFile> photos) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(imports.read(contents(photos)));
    }

    @PostMapping(value = "/confirm", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Registrar la factura revisada",
            description = "Partes: `invoice` (JSON ConfirmInvoiceCommand) y `photos` (las mismas fotos leídas, en "
                    + "el mismo orden). Crea los productos nuevos, registra la compra, sube el stock y guarda la "
                    + "auditoría; todo o nada. Requiere el header `Idempotency-Key`.")
    ResponseEntity<PurchaseDto> confirm(@RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestPart("invoice") ConfirmInvoiceCommand invoice,
            @RequestPart("photos") List<MultipartFile> photos) throws IOException {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(imports.confirm(invoice, contents(photos), idempotencyKey));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Regla de costo de la tienda")
    PurchaseImportSettingsDto settings() {
        return imports.getSettings();
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Cambiar la regla de costo", description = "Solo afecta las compras nuevas.")
    PurchaseImportSettingsDto saveSettings(@RequestBody PurchaseImportSettingsDto settings) {
        // A missing or misspelled field must not silently become "without VAT".
        if (settings.costIncludesTax() == null) {
            throw new IllegalArgumentException("Indica si el costo incluye IVA (costIncludesTax)");
        }
        return imports.saveSettings(settings);
    }

    private static List<InvoicePhoto> contents(List<MultipartFile> photos) throws IOException {
        var contents = new ArrayList<InvoicePhoto>();
        // One more than allowed is enough for the service to reject the request without reading the rest.
        for (MultipartFile photo : photos.stream().limit(5).toList()) {
            contents.add(new InvoicePhoto(photo.getBytes()));
        }
        return contents;
    }

    @PostMapping("/costs")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Calcular el costo por unidad de una revisión",
            description = "Usa la misma cuenta y la regla de costo de la confirmación. No guarda nada.")
    InvoiceCostsDto costs(@RequestBody InvoiceCostsCommand command) {
        return imports.previewCosts(command);
    }

    @PostMapping("/match")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Sugerir proveedor y productos de un borrador",
            description = "Preselecciona solo equivalencias recordadas o nombres exactos y avisa si la factura "
                    + "ya está registrada. No guarda nada.")
    InvoiceMatchDto match(@RequestBody MatchInvoiceCommand command) {
        return imports.match(command);
    }

    @ExceptionHandler(org.springframework.web.bind.MissingRequestHeaderException.class)
    ResponseEntity<Map<String, String>> missingHeader() {
        return ResponseEntity.badRequest().body(Map.of("message", "Falta el header Idempotency-Key"));
    }

    @ExceptionHandler(com.sciencebot.pos.purchaseimports.InvoiceReadingDisabledException.class)
    ResponseEntity<Map<String, String>> disabledForStore(RuntimeException refusal) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", refusal.getMessage()));
    }

    @ExceptionHandler(InvoiceReaderException.class)
    ResponseEntity<Map<String, String>> unavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message",
                "No se pudo leer la factura. Intenta de nuevo o registra la compra manualmente."));
    }
}
