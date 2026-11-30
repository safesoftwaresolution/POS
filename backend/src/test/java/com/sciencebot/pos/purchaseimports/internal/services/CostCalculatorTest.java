package com.sciencebot.pos.purchaseimports.internal.services;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CostCalculatorTest {

    @Test
    void addsRemovesOrKeepsTaxAccordingToBothRules() {
        assertThat(cost("10000", false, true, "19", 1)).isEqualByComparingTo("11900");
        assertThat(cost("11900", true, false, "19", 1)).isEqualByComparingTo("10000");
        assertThat(cost("11900", true, true, null, 1)).isEqualByComparingTo("11900");
        assertThat(cost("10000", false, false, null, 1)).isEqualByComparingTo("10000");
    }

    @Test
    void splitsTheCostAmongTheUnits_roundingOnlyTheMoney() {
        assertThat(cost("10000", true, true, null, 12)).isEqualByComparingTo("833.33");
    }

    @Test
    void requiresTheTaxRateOnlyWhenItHasToConvert() {
        assertThatThrownBy(() -> cost("10000", false, true, null, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void spreadsTheInvoiceDiscountInProportionToEachLine() {
        var shares = CostCalculator.spread(new BigDecimal("1000"),
                List.of(new BigDecimal("3000"), new BigDecimal("1000"), BigDecimal.ZERO));

        assertThat(shares).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("750"), new BigDecimal("250"), BigDecimal.ZERO);
    }

    @Test
    void rejectsADiscountLargerThanTheInvoice() {
        assertThatThrownBy(() -> CostCalculator.spread(BigDecimal.TEN, List.of(BigDecimal.ONE)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static BigDecimal cost(String net, boolean amountsIncludeTax, boolean costIncludesTax, String rate,
            int units) {
        return CostCalculator.unitCost(new BigDecimal(net), amountsIncludeTax, costIncludesTax,
                rate == null ? null : new BigDecimal(rate), units);
    }
}
