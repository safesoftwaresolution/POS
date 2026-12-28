package com.sciencebot.pos.products;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The one place that prices a quantity of a product (weighed-products.md, RN-PESO-003/004). A product sold by unit costs
 * its price times the units, as always. A product sold by weight has its price per kilo and its quantity in whole grams:
 * it costs price × grams ÷ 1000, rounded to whole pesos (half up), which is how a scale prints it and how cash is paid.
 * Sales, returns and purchases price their lines here; no service divides by 1000 on its own.
 */
public final class WeightPricing {

    public static final int GRAMS_PER_KILO = 1000;
    /** Lightest and heaviest line a weighed product accepts: 1 g to 100 kg (RN-PESO-002). */
    public static final int MIN_GRAMS = 1;
    public static final int MAX_GRAMS = 100_000;
    public static final String WEIGHT_OUT_OF_RANGE = "El peso debe estar entre 1 g y 100 kg";

    private static final BigDecimal KILO = BigDecimal.valueOf(GRAMS_PER_KILO);

    private WeightPricing() {
    }

    /** What {@code quantity} of the product costs at {@code price} (per unit, or per kilo when sold by weight). */
    public static BigDecimal amount(BigDecimal price, int quantity, boolean soldByWeight) {
        BigDecimal gross = price.multiply(BigDecimal.valueOf(quantity));
        if (!soldByWeight) {
            return gross;
        }
        return gross.divide(KILO, 0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
    }

    /** Rejects a weighed line outside 1 g – 100 kg. */
    public static void requireValidWeight(int grams) {
        if (grams < MIN_GRAMS || grams > MAX_GRAMS) {
            throw new IllegalArgumentException(WEIGHT_OUT_OF_RANGE);
        }
    }
}
