package com.sciencebot.pos.products;

/**
 * Lets another module refuse turning a product into one sold by weight (weighed-products.md): for example combos,
 * whose fixed price cannot hold a weighing. Throws {@link IllegalArgumentException} with the reason.
 */
public interface WeightChangeValidator {
    void validateBeforeSellingByWeight(Long productId, String productName);
}
