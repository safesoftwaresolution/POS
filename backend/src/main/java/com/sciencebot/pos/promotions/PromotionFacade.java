package com.sciencebot.pos.promotions;

import java.math.BigDecimal;

/**
 * Fixed-amount promotions of the current store and the switch that turns them on. The POS offers them as buttons
 * above the ticket total; a sale only refers to one by id and the server takes its amount from here
 * (see {@code backend/docs/modules/promotions/spec.md}).
 */
public interface PromotionFacade {

    /** The switch and every promotion of the store, by name. */
    PromotionCatalogDto list();

    /** What the POS offers: the store's promotions by name, or none while the switch is off. */
    PromotionCatalogDto listForPos();

    PromotionDto create(SavePromotionCommand command);

    PromotionDto update(Long id, SavePromotionCommand command);

    /** Deletes a promotion; sales already made keep their discount. */
    void delete(Long id);

    /** Turns the store's promotions on or off. */
    void setEnabled(boolean enabled);

    /**
     * Amount of a promotion of the current store that a sale can apply now.
     *
     * @throws IllegalArgumentException when the store has promotions turned off
     * @throws jakarta.persistence.EntityNotFoundException when it does not exist or belongs to another store
     */
    BigDecimal amountForSale(Long id);
}
