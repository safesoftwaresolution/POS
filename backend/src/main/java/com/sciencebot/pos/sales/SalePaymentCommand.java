package com.sciencebot.pos.sales;

import java.math.BigDecimal;

/** One of the two parts of a sale paid with two methods. */
public record SalePaymentCommand(String paymentMethod, BigDecimal amount) {
}
