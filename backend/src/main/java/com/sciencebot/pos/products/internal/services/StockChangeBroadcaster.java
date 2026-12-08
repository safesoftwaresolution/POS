package com.sciencebot.pos.products.internal.services;

import com.sciencebot.pos.products.StockChangedEvent;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * After the transaction that changed a product's stock commits, pushes the stock the database holds when the task
 * runs (not the one that transaction saw). A SINGLE worker does it, in order: two sales committing together still
 * leave screens with the final figure, and the sale's own connection is already released (reading inside the
 * commit callback would need a second connection per sale and starve the pool under load).
 * If the queue ever fills up the event is dropped: screens resync on their next catalog refresh.
 */
@Component
class StockChangeBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(StockChangeBroadcaster.class);

    private final StockStreamRegistry registry;
    private final ProductRepository productRepository;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(10_000), runnable -> {
                Thread thread = new Thread(runnable, "stock-broadcaster");
                thread.setDaemon(true);
                return thread;
            });

    StockChangeBroadcaster(StockStreamRegistry registry, ProductRepository productRepository) {
        this.registry = registry;
        this.productRepository = productRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onStockChanged(StockChangedEvent event) {
        try {
            worker.execute(() -> push(event));
        } catch (RejectedExecutionException e) {
            log.warn("Stock stream queue full; dropping the event for product {}", event.productId());
        }
    }

    private void push(StockChangedEvent event) {
        try {
            Integer current = productRepository.findStockById(event.productId());
            if (current != null) {
                registry.publish(event.storeId(), event.productId(), current);
            }
        } catch (RuntimeException e) {
            log.warn("Could not push the stock of product {}: {}", event.productId(), e.getMessage());
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
