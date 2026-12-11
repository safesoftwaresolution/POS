package com.sciencebot.pos.sales;

import java.math.BigDecimal;

/** The total the cashier saw is not the one the current prices give. */
public class SalePriceChangedException extends RuntimeException {
    public SalePriceChangedException(BigDecimal currentTotal) {
        super("Los precios cambiaron: el total actual es " + currentTotal.stripTrailingZeros().toPlainString()
                + ". Revisa el ticket y vuelve a cobrar.");
    }
}
