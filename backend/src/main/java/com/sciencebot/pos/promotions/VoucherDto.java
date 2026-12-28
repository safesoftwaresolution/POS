package com.sciencebot.pos.promotions;

import java.math.BigDecimal;

/** What a sale records of the voucher it was paid with. */
public record VoucherDto(String name, BigDecimal minPurchase) {
}
