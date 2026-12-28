package com.sciencebot.pos.backoffice;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Una operación de una persona. {@code type}: {@code SALE}, {@code RETURN}, {@code CASH_OPEN}, {@code CASH_CLOSE},
 * {@code CASH_IN}, {@code CASH_OUT}, {@code PURCHASE}, {@code INVENTORY}, {@code CREDIT_PAYMENT}, {@code INCOME} o
 * {@code EXPENSE}. {@code reference} identifica sobre qué fue (factura, proveedor, producto, cliente, categoría) y
 * {@code difference} solo viene en un cierre de caja.
 */
public record BackofficeActivityEventDto(
    LocalDateTime at,
    String type,
    String reference,
    String detail,
    BigDecimal amount,
    BigDecimal difference,
    String paymentMethod
) {}
