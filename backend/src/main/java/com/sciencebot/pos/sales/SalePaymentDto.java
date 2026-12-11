package com.sciencebot.pos.sales;

import java.math.BigDecimal;

public record SalePaymentDto(String paymentMethod, BigDecimal amount) {
}
