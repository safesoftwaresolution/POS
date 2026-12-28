package com.sciencebot.pos.products;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** RN-PESO-003: grams × price per kilo ÷ 1000, in whole pesos rounded half up; units keep price × quantity. */
class WeightPricingTest {

    @Test
    void aWeighedQuantityCostsItsGramsAtThePricePerKiloInWholePesos() {
        assertEquals(new BigDecimal("38475.00"), WeightPricing.amount(new BigDecimal("28500"), 1350, true));
        // 333 g × 12.345/kg = 4110.885 → 4111; 2 g × 250/kg = 0.5 → 1 (half up)
        assertEquals(new BigDecimal("4111.00"), WeightPricing.amount(new BigDecimal("12345"), 333, true));
        assertEquals(new BigDecimal("1.00"), WeightPricing.amount(new BigDecimal("250"), 2, true));
        assertEquals(new BigDecimal("0.00"), WeightPricing.amount(new BigDecimal("250"), 1, true));
    }

    @Test
    void aUnitQuantityKeepsPriceTimesUnits() {
        assertEquals(0, new BigDecimal("9600.75").compareTo(WeightPricing.amount(new BigDecimal("3200.25"), 3, false)));
    }

    @Test
    void aWeighedLineGoesFromOneGramToOneHundredKilos() {
        assertDoesNotThrow(() -> WeightPricing.requireValidWeight(1));
        assertDoesNotThrow(() -> WeightPricing.requireValidWeight(100_000));
        assertEquals("El peso debe estar entre 1 g y 100 kg",
                assertThrows(IllegalArgumentException.class, () -> WeightPricing.requireValidWeight(0)).getMessage());
        assertThrows(IllegalArgumentException.class, () -> WeightPricing.requireValidWeight(100_001));
    }
}
