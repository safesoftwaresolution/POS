package com.sciencebot.pos.products;

/**
 * A product's stock changed inside a transaction. Listeners that push it to screens must wait for the commit
 * ({@code @TransactionalEventListener}), so a rolled-back sale never reaches anyone.
 */
public record StockChangedEvent(Long storeId, Long productId) {
}
