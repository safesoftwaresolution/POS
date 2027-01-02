package com.sciencebot.pos.subscriptions.internal.controllers;

import com.sciencebot.pos.subscriptions.ApprovePlanRequestCommand;
import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.PlanRequestPageDto;
import com.sciencebot.pos.subscriptions.PlanPaymentChannel;
import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import com.sciencebot.pos.subscriptions.ReferenceMatchDto;
import com.sciencebot.pos.subscriptions.RejectPlanRequestCommand;
import com.sciencebot.pos.subscriptions.SetSubscriptionPeriodCommand;
import com.sciencebot.pos.subscriptions.StoreSubscriptionDto;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import com.sciencebot.pos.subscriptions.internal.mappers.PlanRequestMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

@RestController
@RequestMapping("/api/v1/backoffice")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Back Office - Suscripciones", description = "Solicitudes de plan y período de suscripción de los locales")
class BackofficeSubscriptionController {

    private static final int MAX_PAGE_SIZE = 100;

    private final SubscriptionFacade subscriptionFacade;
    private final PlanRequestMapper planRequestMapper;

    BackofficeSubscriptionController(SubscriptionFacade subscriptionFacade, PlanRequestMapper planRequestMapper) {
        this.planRequestMapper = planRequestMapper;
        this.subscriptionFacade = subscriptionFacade;
    }

    @GetMapping("/plan-requests")
    @Operation(summary = "Listar solicitudes de plan",
            description = "De la más reciente a la más antigua. status: PENDING, APPROVED, REJECTED, CANCELED o ALL (también si falta). channel: SUPPORT o ONLINE (si falta, ambos). 400 si el estado o el canal no existe.")
    public ResponseEntity<PlanRequestPageDto> listRequests(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) PlanPaymentChannel channel,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(planRequestMapper.toPage(subscriptionFacade.listRequests(parseStatus(status), channel,
                PageRequest.of(page, Math.min(size, MAX_PAGE_SIZE)))));
    }

    @GetMapping("/plan-requests/reference-matches")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Solicitudes aprobadas con la misma referencia de pago",
            description = "Aviso previo a aprobar: devuelve (hasta 10, la aprobación más reciente primero) las solicitudes APROBADAS cuya "
                    + "referencia es igual a la dada sin distinguir mayúsculas ni espacios en los extremos. Lista vacía si no hay. "
                    + "400 si la referencia falta o está en blanco. No bloquea nada.")
    public ResponseEntity<List<ReferenceMatchDto>> referenceMatches(@RequestParam(required = false) String reference) {
        return ResponseEntity.ok(subscriptionFacade.listReferenceMatches(reference));
    }

    @PostMapping("/plan-requests/{id}/approve")
    @Operation(summary = "Aprobar una solicitud de plan",
            description = "Cambia el plan del local y abre un período pagado. Requiere la referencia del pago recibido por fuera. 409 si no está pendiente o si se paga en línea.")
    public ResponseEntity<PlanRequestDto> approve(@PathVariable Long id, @Valid @RequestBody ApprovePlanRequestCommand command) {
        return ResponseEntity.ok(subscriptionFacade.approveRequest(id, command));
    }

    @PostMapping("/plan-requests/{id}/reject")
    @Operation(summary = "Rechazar una solicitud de plan",
            description = "Requiere un motivo, que se muestra al local. 409 si no está pendiente o si se paga en línea.")
    public ResponseEntity<PlanRequestDto> reject(@PathVariable Long id, @Valid @RequestBody RejectPlanRequestCommand command) {
        return ResponseEntity.ok(subscriptionFacade.rejectRequest(id, command));
    }

    @GetMapping("/subscriptions")
    @Operation(summary = "Suscripciones de todos los locales",
            description = "La que vence primero va primero y las cortesías al final; cada una con su solicitud pendiente.")
    public ResponseEntity<List<StoreSubscriptionDto>> listSubscriptions() {
        return ResponseEntity.ok(subscriptionFacade.listAll());
    }

    @GetMapping("/stores/{storeId}/subscription")
    @Operation(summary = "Suscripción de un local", description = "404 si el local no tiene suscripción.")
    public ResponseEntity<StoreSubscriptionDto> getSubscription(@PathVariable Long storeId) {
        return ResponseEntity.ok(subscriptionFacade.findForStore(storeId)
                .orElseThrow(() -> new EntityNotFoundException("El local no tiene una suscripción.")));
    }

    @PutMapping("/stores/{storeId}/subscription")
    @Operation(summary = "Fijar el período de un local",
            description = "Con fecha queda PAID hasta las 23:59:59 de ese día; con null queda COURTESY sin vencimiento. El plan no cambia. Motivo obligatorio.")
    public ResponseEntity<StoreSubscriptionDto> setPeriod(@PathVariable Long storeId,
                                                          @Valid @RequestBody SetSubscriptionPeriodCommand command) {
        return ResponseEntity.ok(subscriptionFacade.setPeriod(storeId, command));
    }

    /** Missing or ALL means every status; anything else must be a status name. */
    private static PlanRequestStatus parseStatus(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) {
            return null;
        }
        try {
            return PlanRequestStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Estado inválido: " + status + ". Usa " + Arrays.toString(PlanRequestStatus.values()) + " o ALL.");
        }
    }
}
