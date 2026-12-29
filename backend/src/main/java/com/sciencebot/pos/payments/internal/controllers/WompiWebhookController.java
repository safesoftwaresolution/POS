package com.sciencebot.pos.payments.internal.controllers;

import com.sciencebot.pos.payments.internal.services.WompiWebhookHandler;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public endpoint (no JWT, {@code permitAll} in SecurityConfig): its only authentication is the event signature.
 * Wompi retries after 30 minutes, 3 hours and 24 hours when the answer is not 200, so an unexpected error is left
 * to bubble up as a 5xx.
 */
@RestController
@RequestMapping("/api/v1/payments/wompi")
@Hidden
class WompiWebhookController {

    private final WompiWebhookHandler handler;

    WompiWebhookController(WompiWebhookHandler handler) {
        this.handler = handler;
    }

    @PostMapping("/events")
    ResponseEntity<Map<String, String>> receive(@RequestBody(required = false) String body) {
        return switch (handler.handle(body)) {
            case DISABLED -> ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            case BAD_REQUEST -> ResponseEntity.badRequest().body(Map.of("error", "BadRequest"));
            case INVALID_SIGNATURE -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "InvalidSignature"));
            case IGNORED, APPLIED -> ResponseEntity.ok().build();
        };
    }
}
