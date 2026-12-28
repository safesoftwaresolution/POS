package com.sciencebot.pos.stores;

/**
 * Whose plan and subscription a store runs on: a branch of a business inherits the main store's. Declared here so
 * {@code stores} and {@code subscriptions} can ask without depending on {@code businesses}, which implements it.
 */
@FunctionalInterface
public interface PlanStoreResolver {

    /** The main store of its business, or {@code storeId} itself when it is not a branch (or is null). */
    Long planStoreId(Long storeId);

    default boolean inheritsPlan(Long storeId) {
        return storeId != null && !storeId.equals(planStoreId(storeId));
    }
}
