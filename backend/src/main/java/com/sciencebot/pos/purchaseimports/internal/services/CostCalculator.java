package com.sciencebot.pos.purchaseimports.internal.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Money arithmetic of a confirmed invoice. Only money is rounded, never quantities. */
final class CostCalculator {
    private static final int WORK_SCALE = 10;

    private CostCalculator() {
    }

    /**
     * @param netAmount what the line costs after every discount, on the tax basis given by {@code amountsIncludeTax}
     * @return cost of one unit, with or without VAT according to the store rule
     */
    static BigDecimal unitCost(BigDecimal netAmount, boolean amountsIncludeTax, boolean costIncludesTax,
            BigDecimal taxRate, int units) {
        BigDecimal amount = netAmount;
        if (amountsIncludeTax != costIncludesTax) {
            if (taxRate == null) {
                throw new IllegalArgumentException("Indica el IVA de cada línea para calcular el costo");
            }
            BigDecimal factor = BigDecimal.ONE.add(taxRate.movePointLeft(2));
            amount = costIncludesTax
                    ? netAmount.multiply(factor)
                    : netAmount.divide(factor, WORK_SCALE, RoundingMode.HALF_UP);
        }
        return amount.divide(BigDecimal.valueOf(units), 2, RoundingMode.HALF_UP);
    }

    /** Splits an invoice-wide discount in proportion to the amount of each line. */
    static List<BigDecimal> spread(BigDecimal discount, List<BigDecimal> amounts) {
        BigDecimal total = amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (discount.compareTo(total) > 0) {
            throw new IllegalArgumentException("El descuento de la factura no puede superar el valor de las líneas");
        }
        return amounts.stream()
                .map(amount -> total.signum() == 0 ? BigDecimal.ZERO
                        : discount.multiply(amount).divide(total, WORK_SCALE, RoundingMode.HALF_UP))
                .toList();
    }
}
