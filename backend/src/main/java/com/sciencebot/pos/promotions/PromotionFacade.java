package com.sciencebot.pos.promotions;

import java.math.BigDecimal;
import java.util.List;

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

    /**
     * The voucher terms a sale of {@code gross} pesos records when the promotion is a voucher; empty for a plain one.
     *
     * @throws IllegalArgumentException when the voucher does not apply to that purchase today
     */
    java.util.Optional<VoucherDto> voucherForSale(Long id, BigDecimal gross);

    /** Every product promotion of the store (fixed price for a product or a presentation), valid or not. */
    List<ProductPromotionDto> listProductPromotions();

    /** What the POS offers today: product promotions valid today, or none while the switch is off. */
    List<ProductPromotionDto> listProductPromotionsForPos();

    ProductPromotionDto createProductPromotion(SaveProductPromotionCommand command);

    ProductPromotionDto updateProductPromotion(Long id, SaveProductPromotionCommand command);

    /** Deletes a product promotion; sales already made keep the promotion name and prices on their lines. */
    void deleteProductPromotion(Long id);

    /**
     * Price a sale line takes from a product promotion valid today for exactly that product and presentation
     * (null presentation = the loose unit).
     *
     * @throws IllegalArgumentException when the switch is off, it is not valid today or it is not for that item
     * @throws jakarta.persistence.EntityNotFoundException when it does not exist or belongs to another store
     */
    ProductPromotionPriceDto priceForSale(Long promotionId, Long productId, Long presentationId);
}
