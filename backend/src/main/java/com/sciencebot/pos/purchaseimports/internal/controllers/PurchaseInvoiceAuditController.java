package com.sciencebot.pos.purchaseimports.internal.controllers;

import com.sciencebot.pos.purchaseimports.PurchaseInvoiceAuditDto;
import com.sciencebot.pos.purchaseimports.PurchaseInvoiceAuditFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Not conditional: the evidence stays available after reading invoices is turned off. */
@RestController
@RequestMapping("/api/v1/purchase-invoices")
@Tag(name = "🧾 Compras", description = "Evidencia de las compras registradas desde fotos")
class PurchaseInvoiceAuditController {

    private final PurchaseInvoiceAuditFacade audits;

    PurchaseInvoiceAuditController(PurchaseInvoiceAuditFacade audits) {
        this.audits = audits;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Compras registradas desde fotos, de la más reciente a la más antigua")
    org.springframework.data.domain.Page<PurchaseInvoiceAuditFacade.Summary> list(
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "0") int page,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "10") int size) {
        return audits.list(org.springframework.data.domain.PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 50)));
    }

    @GetMapping("/{purchaseId}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Auditoría de una compra registrada desde fotos")
    ResponseEntity<PurchaseInvoiceAuditDto> get(@PathVariable Long purchaseId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(audits.getByPurchase(purchaseId));
    }

    @GetMapping("/{purchaseId}/photos/{position}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Foto de la factura de una compra", description = "La posición empieza en 0.")
    ResponseEntity<byte[]> photo(@PathVariable Long purchaseId, @PathVariable int position) {
        var photo = audits.loadPhoto(purchaseId, position);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_TYPE, photo.contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.content());
    }
}
