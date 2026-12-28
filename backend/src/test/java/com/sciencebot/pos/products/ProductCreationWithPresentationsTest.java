package com.sciencebot.pos.products;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.internal.repositories.ProductPresentationRepository;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A product can be created together with its presentations in one request: all of it or nothing.
 * Not {@code @Transactional} on purpose: the "nothing" half needs createProduct to roll back its own transaction,
 * which a test transaction around it would hide. Each test removes what it created.
 */
@SpringBootTest
class ProductCreationWithPresentationsTest {

    private static final Long STORE_ID = 1L;

    @Autowired private ProductFacade productFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductPresentationRepository presentationRepository;

    private final String tag = "CPP-" + System.nanoTime();
    private final List<Long> createdProducts = new ArrayList<>();
    private Long categoryId;

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(STORE_ID);
        categoryId = categoryFacade.listAll().getFirst().id();
    }

    @AfterEach
    void tearDown() {
        for (Long productId : createdProducts) {
            presentationRepository.deleteAll(
                    presentationRepository.findByStoreIdAndProductIdOrderByUnitsPerPresentation(STORE_ID, productId));
            productRepository.deleteById(productId);
        }
        TenantContext.clear();
    }

    /** A unit costs 1000 and sells for 1500. */
    private CreateProductCommand product(String suffix, List<SavePresentationCommand> presentations) {
        return new CreateProductCommand(tag + suffix, null, "Gaseosa " + tag + suffix, categoryId, null,
                new BigDecimal("1000"), new BigDecimal("1500"), 5, 0, null, null, BigDecimal.ZERO, null, null,
                presentations);
    }

    @Test
    void createsTheProductWithItsPresentationsAndTheStockStaysInUnits() {
        ProductDto created = productFacade.createProduct(product("-A", List.of(
                new SavePresentationCommand("Caja x24", 24, new BigDecimal("30000"), "CJ-" + tag, null),
                new SavePresentationCommand("Paquete x12", 12, new BigDecimal("16000"), null, null))));
        createdProducts.add(created.id());

        List<PresentationDto> presentations = productFacade.listPresentations(created.id());

        assertEquals(List.of("Paquete x12", "Caja x24"), presentations.stream().map(PresentationDto::name).toList());
        assertEquals(List.of(12, 24), presentations.stream().map(PresentationDto::unitsPerPresentation).toList());
        assertEquals(0, new BigDecimal("30000").compareTo(presentations.get(1).salePrice()));
        assertEquals("CJ-" + tag, presentations.get(1).barcode());
        assertTrue(presentations.stream().allMatch(PresentationDto::active));
        assertEquals(0, productRepository.findStockById(created.id()), "presentations bring no stock of their own");
    }

    @Test
    void anInvalidPresentationLeavesNoProductBehind() {
        // 24 units at 1000 cost 24000: a box at 20000 loses money and is rejected
        CreateProductCommand invalid = product("-B", List.of(
                new SavePresentationCommand("Caja x24", 24, new BigDecimal("20000"), null, null)));

        assertThrows(IllegalArgumentException.class, () -> productFacade.createProduct(invalid));

        assertFalse(productRepository.existsByStoreIdAndInternalCode(STORE_ID, tag + "-B"),
                "the product rolls back together with its invalid presentation");
    }

    @Test
    void withoutPresentationsTheProductIsCreatedAsBefore() {
        ProductDto created = productFacade.createProduct(product("-C", null));
        createdProducts.add(created.id());

        assertTrue(productFacade.listPresentations(created.id()).isEmpty());
        assertTrue(productRepository.existsByStoreIdAndInternalCode(STORE_ID, tag + "-C"));
    }
}
