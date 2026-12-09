package com.sciencebot.pos.products;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import jakarta.persistence.EntityNotFoundException;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Presentations: a pack is another way of selling the SAME product, with its own price and barcode, never its own stock. */
@SpringBootTest
@Transactional
class PresentationServiceTest {

    @Autowired private ProductFacade productFacade;
    @Autowired private ProductRepository productRepository;

    private final String tag = "PRES-" + System.nanoTime();
    private Product product;

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);
        product = save(1L, "-A", "B-" + tag + "A");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private Product save(long storeId, String suffix, String barcode) {
        Product p = new Product();
        p.setStoreId(storeId);
        p.setInternalCode(tag + suffix);
        p.setBarcode(barcode);
        p.setName("Producto " + tag + suffix);
        p.setCategoryId(1L);
        p.setPurchasePrice(new BigDecimal("100"));
        p.setSalePrice(new BigDecimal("150"));
        p.setActive(true);
        p.setQuantityAvailable(60);
        return productRepository.save(p);
    }

    private static SavePresentationCommand pack(String barcode, String price) {
        return new SavePresentationCommand("Paquete x20", 20, new BigDecimal(price), barcode, null);
    }

    @Test
    void createsAPackWithItsOwnPriceAndTheStockStaysInTheProduct() {
        PresentationDto created = productFacade.createPresentation(product.getId(), pack("PK-" + tag, "2800"));

        assertEquals(20, created.unitsPerPresentation());
        assertEquals(0, new BigDecimal("2800").compareTo(created.salePrice()));
        assertTrue(created.active());
        assertEquals(60, productRepository.findStockById(product.getId()), "the presentation has no stock of its own");
        assertEquals(List.of(created), productFacade.listPresentations(product.getId()));
        assertTrue(productFacade.findActivePresentation(product.getId(), created.id()).isPresent());
    }

    @Test
    void aPackNeedsAtLeastTwoUnitsAndCannotBeSoldBelowTheCostOfItsUnits() {
        assertThrows(IllegalArgumentException.class, () -> productFacade.createPresentation(product.getId(),
                new SavePresentationCommand("Par", 1, new BigDecimal("500"), null, null)));
        // 20 units cost 100 each = 2000: 1999 loses money, 2000 is accepted
        assertThrows(IllegalArgumentException.class, () -> productFacade.createPresentation(product.getId(), pack(null, "1999")));
        productFacade.createPresentation(product.getId(), pack(null, "2000"));
    }

    @Test
    void aBarcodeCannotRepeatAmongProductsAndPresentationsOfTheStore() {
        productFacade.createPresentation(product.getId(), pack("PK-" + tag, "2800"));

        assertThrows(IllegalArgumentException.class,
                () -> productFacade.createPresentation(product.getId(), pack("PK-" + tag, "2900")));
        assertThrows(IllegalArgumentException.class,
                () -> productFacade.createPresentation(product.getId(), pack(product.getBarcode(), "2900")));
        // and a product cannot take the barcode of a presentation either
        Product other = save(1L, "-B", null);
        assertThrows(IllegalArgumentException.class, () -> productFacade.updateProduct(other.getId(),
                new UpdateProductCommand("Otro", null, 1L, null, new BigDecimal("100"), new BigDecimal("150"),
                        "PK-" + tag, 0, null)));
    }

    @Test
    void aStoreAllowsAtMostFiveActivePresentationsAndDeactivatingFreesASlot() {
        PresentationDto first = null;
        for (int i = 0; i < 5; i++) {
            PresentationDto p = productFacade.createPresentation(product.getId(),
                    new SavePresentationCommand("Caja " + i, 2 + i, new BigDecimal("1000"), null, null));
            if (first == null) first = p;
        }
        assertThrows(IllegalArgumentException.class, () -> productFacade.createPresentation(product.getId(),
                new SavePresentationCommand("Extra", 50, new BigDecimal("9000"), null, null)));

        productFacade.changePresentationStatus(product.getId(), first.id(), false);
        assertFalse(productFacade.findActivePresentation(product.getId(), first.id()).isPresent(), "inactive: not sellable");
        productFacade.createPresentation(product.getId(), new SavePresentationCommand("Extra", 50, new BigDecimal("9000"), null, null));
    }

    @Test
    void anotherStoreCannotSeeOrChangeThem() {
        PresentationDto created = productFacade.createPresentation(product.getId(), pack(null, "2800"));

        TenantContext.setStoreId(2L);
        assertThrows(EntityNotFoundException.class, () -> productFacade.listPresentations(product.getId()));
        assertThrows(EntityNotFoundException.class, () -> productFacade.updatePresentation(product.getId(), created.id(), pack(null, "2800")));
        assertFalse(productFacade.findActivePresentation(product.getId(), created.id()).isPresent());
    }

    @Test
    void thePosCatalogCarriesTheActivePresentationsOfEachProduct() {
        PresentationDto created = productFacade.createPresentation(product.getId(), pack("PK-" + tag, "2800"));

        PosProductDto line = productFacade.listForPos().stream()
                .filter(p -> p.id().equals(product.getId())).findFirst().orElseThrow();

        assertEquals(List.of(created), line.presentations());
    }
}
