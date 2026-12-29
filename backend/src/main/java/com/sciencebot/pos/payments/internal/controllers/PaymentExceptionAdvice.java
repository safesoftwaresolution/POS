package com.sciencebot.pos.payments.internal.controllers;

import com.sciencebot.pos.payments.PaymentProviderUnavailableException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.HashMap;
import java.util.Map;

/**
 * The provider being down is a 502, not the 500 the global catch-all would answer. Runs before the global handler so
 * it also covers controllers of other modules that call {@code PaymentFacade}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class PaymentExceptionAdvice {

    @ExceptionHandler(PaymentProviderUnavailableException.class)
    ResponseEntity<Map<String, String>> handleProviderUnavailable(PaymentProviderUnavailableException ex) {
        Map<String, String> response = new HashMap<>();
        response.put("error", HttpStatus.BAD_GATEWAY.getReasonPhrase());
        response.put("message", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(response);
    }
}
