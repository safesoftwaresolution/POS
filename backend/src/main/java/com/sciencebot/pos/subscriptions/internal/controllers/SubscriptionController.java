package com.sciencebot.pos.subscriptions.internal.controllers;

import com.sciencebot.pos.subscriptions.CreatePlanRequestCommand;
import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.StoreSubscriptionDto;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/subscriptions")
@Tag(name = "Suscripciones", description = "Suscripción del local: prueba, vencimiento, gracia y solo lectura")
class SubscriptionController {

    private final SubscriptionFacade subscriptionFacade;

    SubscriptionController(SubscriptionFacade subscriptionFacade) {
        this.subscriptionFacade = subscriptionFacade;
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Mi suscripción",
            description = "Estado efectivo de la suscripción del local en contexto, con su solicitud de plan pendiente. 404 si el local no tiene suscripción.")
    public ResponseEntity<StoreSubscriptionDto> getMine() {
        return ResponseEntity.ok(subscriptionFacade.getMine());
    }

    @PostMapping("/me/requests")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Solicitar un plan",
            description = "El plan debe tener precio para el período elegido (400 si no) y el local solo puede tener una solicitud pendiente (409). "
                    + "El monto queda fijado en la solicitud.")
    public ResponseEntity<PlanRequestDto> requestPlan(@Valid @RequestBody CreatePlanRequestCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(subscriptionFacade.requestPlan(command));
    }

    @DeleteMapping("/me/requests/{id}")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Cancelar mi solicitud de plan pendiente",
            description = "404 si la solicitud no es de mi local; 409 si ya no está pendiente.")
    public ResponseEntity<Void> cancelRequest(@PathVariable Long id) {
        subscriptionFacade.cancelRequest(id);
        return ResponseEntity.noContent().build();
    }
}
