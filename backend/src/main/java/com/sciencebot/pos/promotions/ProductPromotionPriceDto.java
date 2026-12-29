package com.sciencebot.pos.promotions;

import java.math.BigDecimal;

/**
 * What a sale line takes from a product promotion that is valid today: its id, its name, the price of each unit and how
 * many equal units form a group (the line quantity must be a multiple of it).
 */
public record ProductPromotionPriceDto(Long id, String name, BigDecimal price, int requiredQuantity) {

    /** @throws IllegalArgumentException when the quantity leaves an incomplete group */
    public void requireCompleteGroups(int quantity) {
        if (quantity % requiredQuantity != 0) {
            throw new IllegalArgumentException("La promoción " + name + " aplica por grupos de " + requiredQuantity
                    + " unidades iguales");
        }
    }
}
