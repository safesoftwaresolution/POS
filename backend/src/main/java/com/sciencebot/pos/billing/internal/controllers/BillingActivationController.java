package com.sciencebot.pos.billing.internal.controllers;

import com.sciencebot.pos.billing.dto.BillingActivationDto;
import com.sciencebot.pos.billing.dto.BillingActivationSummaryDto;
import com.sciencebot.pos.billing.dto.BillingActivationStatus;
import com.sciencebot.pos.billing.dto.BillingEnvironment;
import com.sciencebot.pos.billing.internal.controllers.doc.BillingActivationApiDoc;
import com.sciencebot.pos.billing.internal.services.DocumentQuotaService;
import com.sciencebot.pos.billing.internal.services.StoreBillingConfigService;
import com.sciencebot.pos.config.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Facturación electrónica vista desde el local: su estado actual y la solicitud de activación.
 * Las credenciales las carga el SUPER_ADMIN (ver {@link StoreBillingConfigController}); este
 * controlador nunca las expone ni las recibe.
 */
@RestController
@RequestMapping("/api/v1/billing/activation")
public class BillingActivationController implements BillingActivationApiDoc {

    private final StoreBillingConfigService service;
    private final DocumentQuotaService documentQuota;

    public BillingActivationController(StoreBillingConfigService service, DocumentQuotaService documentQuota) {
        this.service = service;
        this.documentQuota = documentQuota;
    }

    @Override
    @GetMapping("/status")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR')")
    public ResponseEntity<BillingActivationDto> getStatus() {
        return ResponseEntity.ok(service.get(requireStoreId()));
    }

    @Override
    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMINISTRATOR', 'SUPERVISOR', 'SELLER')")
    public ResponseEntity<BillingActivationSummaryDto> getSummary() {
        Long storeId = requireStoreId();
        BillingActivationDto activation = service.get(storeId);
        // The plan's yearly quota only limits real invoices: it is read only for an active store in PRODUCTION.
        boolean limited = activation.status() == BillingActivationStatus.ACTIVE
                && activation.environment() == BillingEnvironment.PRODUCTION;
        return ResponseEntity.ok(BillingActivationSummaryDto.of(activation,
                limited ? documentQuota.status(storeId) : null));
    }

    @Override
    @PostMapping("/request")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public ResponseEntity<BillingActivationDto> requestActivation(Authentication authentication) {
        return ResponseEntity.ok(service.requestActivation(requireStoreId(), authentication.getName()));
    }

    private static Long requireStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
