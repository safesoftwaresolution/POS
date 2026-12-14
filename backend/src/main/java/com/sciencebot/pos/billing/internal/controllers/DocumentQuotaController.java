package com.sciencebot.pos.billing.internal.controllers;

import com.sciencebot.pos.billing.dto.DocumentQuotaDto;
import com.sciencebot.pos.billing.dto.GrantDocumentsRequest;
import com.sciencebot.pos.billing.internal.controllers.doc.DocumentQuotaApiDoc;
import com.sciencebot.pos.billing.internal.services.DocumentQuotaService;
import com.sciencebot.pos.config.tenant.TenantContext;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Yearly document quota of the plan: the store sees its own, the SUPER_ADMIN sees any store's and grants more. */
@RestController
public class DocumentQuotaController implements DocumentQuotaApiDoc {

    private final DocumentQuotaService service;

    public DocumentQuotaController(DocumentQuotaService service) {
        this.service = service;
    }

    @Override
    @GetMapping("/api/v1/billing/document-quota")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR')")
    public ResponseEntity<DocumentQuotaDto> getMine() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return ResponseEntity.ok(service.status(storeId));
    }

    @Override
    @GetMapping("/api/v1/backoffice/stores/{storeId}/billing/document-quota")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<DocumentQuotaDto> getForStore(@PathVariable Long storeId) {
        return ResponseEntity.ok(service.status(storeId));
    }

    @Override
    @PostMapping("/api/v1/backoffice/stores/{storeId}/billing/document-quota/grants")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<DocumentQuotaDto> grant(@PathVariable Long storeId,
                                                  @Valid @RequestBody GrantDocumentsRequest request,
                                                  Authentication authentication) {
        return ResponseEntity.ok(service.grant(storeId, request.documents(), request.reason(), authentication.getName()));
    }
}
