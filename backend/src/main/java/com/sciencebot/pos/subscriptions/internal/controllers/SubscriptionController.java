package com.sciencebot.pos.subscriptions.internal.controllers;

import com.sciencebot.pos.subscriptions.CreatePlanRequestCommand;
import com.sciencebot.pos.payments.CheckoutDto;
import com.sciencebot.pos.subscriptions.PlanPaymentSyncDto;
import com.sciencebot.pos.subscriptions.PlanRequestDto;
import com.sciencebot.pos.subscriptions.StoreSubscriptionDto;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
import com.sciencebot.pos.subscriptions.SyncPlanPaymentCommand;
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

    @PostMapping("/me/checkout")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Pagar un plan en línea",
            description = "Crea la solicitud y su pago en Wompi en un solo paso y devuelve la URL a la que hay que enviar al navegador. "
                    + "Mismas reglas que solicitar un plan (400 sin precio, 409 con una solicitud pendiente); 409 si los pagos en línea "
                    + "no están disponibles. Si el pago no se puede iniciar, no queda ninguna solicitud. Se permite con el local en solo lectura.")
    public ResponseEntity<CheckoutDto> payOnline(@Valid @RequestBody CreatePlanRequestCommand command) {
        return ResponseEntity.status(HttpStatus.CREATED).body(subscriptionFacade.payPlanOnline(command));
    }

    @PostMapping("/me/requests/{id}/checkout")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Pagar mi solicitud de plan en línea",
            description = "Crea el pago en Wompi y devuelve la URL a la que hay que enviar al navegador. 404 si la solicitud no es de mi local; "
                    + "409 si ya no está pendiente, si los pagos en línea no están disponibles o si ya hay un pago en proceso. "
                    + "Se permite con el local en solo lectura. La solicitud solo se aprueba cuando Wompi confirma el pago.")
    public ResponseEntity<CheckoutDto> startCheckout(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.CREATED).body(subscriptionFacade.startPlanRequestCheckout(id));
    }

    @PostMapping("/me/payments/sync")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    @Operation(summary = "Confirmar el pago al volver de Wompi",
            description = "Consulta la transacción en Wompi y aplica el resultado; devuelve el estado del pago y el de la solicitud. "
                    + "404 si la transacción no es de un pago de mi local, 409 si los pagos en línea no están disponibles, "
                    + "502 si no se pudo consultar Wompi. La redirección por sí sola nunca aprueba nada.")
    public ResponseEntity<PlanPaymentSyncDto> syncPayment(@Valid @RequestBody SyncPlanPaymentCommand command) {
        return ResponseEntity.ok(subscriptionFacade.syncPlanPayment(command.transactionId()));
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
