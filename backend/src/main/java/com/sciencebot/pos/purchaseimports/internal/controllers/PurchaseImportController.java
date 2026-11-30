package com.sciencebot.pos.purchaseimports.internal.controllers;

import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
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
        var contents = new ArrayList<InvoicePhoto>();
        // One more than allowed is enough for the service to reject the request without reading the rest.
        for (MultipartFile photo : photos.stream().limit(5).toList()) {
            contents.add(new InvoicePhoto(photo.getBytes()));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(imports.read(contents));
    }

    @PostMapping("/match")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Sugerir proveedor y productos de un borrador",
            description = "Preselecciona solo equivalencias recordadas o nombres exactos y avisa si la factura "
                    + "ya está registrada. No guarda nada.")
    InvoiceMatchDto match(@RequestBody MatchInvoiceCommand command) {
        return imports.match(command);
    }

    @ExceptionHandler(InvoiceReaderException.class)
    ResponseEntity<Map<String, String>> unavailable() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message",
                "No se pudo leer la factura. Intenta de nuevo o registra la compra manualmente."));
    }
}
