package com.sciencebot.pos.combos;

import java.util.List;
import java.util.Optional;

/**
 * Combos of the current store: fixed-price bundles of products and presentations. A combo has no stock: selling it
 * moves its components' stock (see {@code backend/docs/modules/combos/spec.md}).
 */
public interface ComboFacade {

    /** Every combo of the current store, active or not, by name. */
    List<ComboDto> list();

    /** Combos the POS can offer: active, with every product and presentation active. */
    List<ComboDto> listForPos();

    /** A combo of the current store, active or not; empty if it does not exist or belongs to another store. */
    Optional<ComboDto> getById(Long id);

    ComboDto create(SaveComboCommand command);

    ComboDto update(Long id, SaveComboCommand command);

    /** Activates or deactivates a combo; sales already made do not change. */
    void changeStatus(Long id, boolean active);
}
