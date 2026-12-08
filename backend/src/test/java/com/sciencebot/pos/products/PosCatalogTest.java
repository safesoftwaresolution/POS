package com.sciencebot.pos.products;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The POS catalog is one light response: active products of the current store only, with the category name resolved. */
@SpringBootTest
@Transactional
class PosCatalogTest {

    @Autowired
    private ProductFacade productFacade;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private CategoryFacade categoryFacade;

    private final String tag = "POSCAT-" + System.nanoTime();

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Product save(long storeId, String suffix, boolean active, int stock) {
        Product product = new Product();
        product.setStoreId(storeId);
        product.setInternalCode(tag + suffix);
        product.setName("Producto " + tag + suffix);
        product.setCategoryId(1L);
        product.setPurchasePrice(BigDecimal.ONE);
        product.setSalePrice(BigDecimal.TEN);
        product.setActive(active);
        product.setQuantityAvailable(stock);
        product.setMinStock(2);
        return productRepository.save(product);
    }

    @Test
    void returnsOnlyActiveProductsOfTheCurrentStoreWithTheLightFields() {
        Product mine = save(1L, "-A", true, 7);
        save(1L, "-INACTIVE", false, 7);
        save(2L, "-OTHER", true, 7);

        List<PosProductDto> catalog = productFacade.listForPos();

        PosProductDto line = catalog.stream().filter(p -> p.id().equals(mine.getId())).findFirst().orElseThrow();
        assertEquals(tag + "-A", line.internalCode());
        assertEquals(7, line.quantityAvailable());
        assertEquals(2, line.minStock());
        assertEquals(0, BigDecimal.TEN.compareTo(line.salePrice()));
        assertEquals(categoryFacade.getById(1L).orElseThrow().name(), line.categoryName());
        assertTrue(catalog.stream().noneMatch(p -> p.internalCode().startsWith(tag) && !p.internalCode().endsWith("-A")),
                "inactive products and other stores' products must not appear");
        assertFalse(catalog.isEmpty());
    }
}
