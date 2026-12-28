package com.sciencebot.pos.products;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import com.sciencebot.pos.products.internal.services.StockStreamRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.http.server.ServerHttpResponse;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stock changes reach the open screens of the SAME store, only after the transaction commits, carrying the stock
 * the database holds at that moment. Not transactional itself: each case commits or rolls back for real.
 */
@SpringBootTest
class StockStreamTest {

    /** Records what the registry sends instead of writing to a socket. */
    private static final class Capturing extends SseEmitter {
        final List<String> sent = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            sent.add(builder.build().stream().map(d -> String.valueOf(d.getData())).collect(Collectors.joining())
                    .replaceAll("(?s).*data:([{].*?[}]).*", "$1"));
        }

        @Override
        protected void extendResponse(ServerHttpResponse outputMessage) {
            // no real response in this test
        }
    }

    @Autowired private ProductFacade productFacade;
    @Autowired private ProductRepository productRepository;
    @Autowired private StockStreamRegistry registry;
    @Autowired private PlatformTransactionManager transactionManager;

    private Long productId;
    private final Capturing sameStore = new Capturing();
    private final Capturing otherStore = new Capturing();

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);
        Product product = new Product();
        product.setStoreId(1L);
        product.setInternalCode("STREAM-" + System.nanoTime());
        product.setName("Producto stream");
        product.setCategoryId(1L);
        product.setPurchasePrice(BigDecimal.ONE);
        product.setSalePrice(BigDecimal.TEN);
        product.setActive(true);
        product.setQuantityAvailable(10);
        productId = productRepository.save(product).getId();
        registry.register(1L, sameStore);
        registry.register(2L, otherStore);
    }

    @AfterEach
    void tearDown() {
        productRepository.deleteById(productId);
        TenantContext.clear();
    }

    private void sell(int delta) {
        new TransactionTemplate(transactionManager).executeWithoutResult(s -> productFacade.adjustStock(productId, delta));
    }

    /** The push is asynchronous (after the commit), so tests wait for what they expect to arrive. */
    private static void waitFor(Capturing capturing, int messages) throws InterruptedException {
        long limit = System.currentTimeMillis() + 5_000;
        while (capturing.sent.size() < messages && System.currentTimeMillis() < limit) {
            Thread.sleep(20);
        }
    }

    private String message(int stock) {
        return "{\"productId\":" + productId + ",\"quantityAvailable\":" + stock + "}";
    }

    @Test
    void aCommittedSaleReachesOnlyTheScreensOfThatStoreWithTheFinalStock() throws Exception {
        sell(-3);
        waitFor(sameStore, 1);

        assertEquals(List.of(message(7)), sameStore.sent);
        assertTrue(otherStore.sent.isEmpty(), "another store must not hear it");
    }

    @Test
    void aRolledBackSaleSendsNothing() throws Exception {
        new TransactionTemplate(transactionManager).executeWithoutResult(s -> {
            productFacade.adjustStock(productId, -3);
            s.setRollbackOnly();
        });
        sell(-1); // control: its message is the only one that may arrive, and it carries the real stock
        waitFor(sameStore, 1);

        assertEquals(List.of(message(9)), sameStore.sent);
    }

    @Test
    void aRejectedOversellSendsNothing() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> sell(-11));
        sell(-1);
        waitFor(sameStore, 1);

        assertEquals(List.of(message(9)), sameStore.sent);
    }

    @Test
    void sequentialSalesArriveInOrderEndingWithTheFinalStock() throws Exception {
        sell(-1);
        sell(-1);
        sell(-1);
        waitFor(sameStore, 3);

        assertEquals(message(7), sameStore.sent.get(sameStore.sent.size() - 1));
    }

    @Test
    void aStoreCannotOpenMoreStreamsThanTheLimit() {
        Long store = 987_654L;
        boolean rejected = false;
        for (int i = 0; i < 200 && !rejected; i++) {
            rejected = !registry.register(store, new Capturing());
        }
        assertTrue(rejected, "the registry must refuse streams past the per-store limit");
        assertFalse(registry.register(store, new Capturing()));
    }
}
