package com.sciencebot.pos.products;

import com.sciencebot.pos.config.tenant.TenantContext;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A product sold by weight (weighed-products.md, RN-PESO-001): stock in grams, prices per kilo, an optional scale code. */
@SpringBootTest
@Transactional
class WeighedProductTest {

    @Autowired private ProductFacade productFacade;
    @Autowired private ProductRepository productRepository;

    private final String tag = "PESO-" + System.nanoTime();

    @BeforeEach
    void setUp() {
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private CreateProductCommand command(String suffix, boolean weighed, String plu, int stock,
                                         List<SavePresentationCommand> presentations) {
        return new CreateProductCommand(tag + suffix, null, "Carne " + tag + suffix, 1L, null,
                new BigDecimal("18000"), new BigDecimal("28500"), 2000, stock, null, null, BigDecimal.ZERO, null,
                null, presentations, weighed, plu);
    }

    private static String plu() {
        return String.valueOf(100000 + (System.nanoTime() % 900000));
    }

    private UpdateProductCommand update(ProductDto product, Boolean weighed, String plu) {
        return new UpdateProductCommand(product.name(), null, 1L, null, product.purchasePrice(), product.salePrice(),
                null, product.minStock(), null, null, null, weighed, plu);
    }

    @Test
    void aWeighedProductKeepsItsGramsItsPricePerKiloAndItsScaleCode() {
        String plu = plu();

        ProductDto created = productFacade.createProduct(command("-A", true, plu, 12450, null));

        assertTrue(created.soldByWeight());
        assertEquals(plu, created.scalePlu());
        assertEquals(12450, created.quantityAvailable(), "12,450 kg are kept as grams");
        assertEquals(0, new BigDecimal("28500").compareTo(created.salePrice()), "the price stays per kilo");
        PosProductDto pos = productFacade.listForPos().stream().filter(p -> p.id().equals(created.id())).findFirst().orElseThrow();
        assertTrue(pos.soldByWeight());
        assertEquals(plu, pos.scalePlu());
    }

    @Test
    void aProductCreatedWithoutTheFlagIsSoldByUnitAsBefore() {
        ProductDto created = productFacade.createProduct(new CreateProductCommand(tag + "-U", null, "Arroz " + tag, 1L, null,
                new BigDecimal("2500"), new BigDecimal("3200"), 5, 40, null, null, BigDecimal.ZERO, null));

        assertFalse(created.soldByWeight());
        assertNull(created.scalePlu());
        assertEquals(40, created.quantityAvailable());
    }

    @Test
    void theScaleCodeIsDigitsOnlyUpToSixUniqueInTheStoreAndOnlyForWeighedProducts() {
        String plu = plu();
        productFacade.createProduct(command("-A", true, plu, 0, null));

        assertEquals("Ya existe un producto con el código de balanza: " + plu, assertThrows(IllegalArgumentException.class,
                () -> productFacade.createProduct(command("-B", true, plu, 0, null))).getMessage());
        assertEquals("El código de balanza debe tener solo dígitos (máximo 6)", assertThrows(IllegalArgumentException.class,
                () -> productFacade.createProduct(command("-C", true, "12A45", 0, null))).getMessage());
        assertEquals("El código de balanza debe tener solo dígitos (máximo 6)", assertThrows(IllegalArgumentException.class,
                () -> productFacade.createProduct(command("-D", true, "1234567", 0, null))).getMessage());
        assertEquals("El código de balanza solo aplica a productos por peso", assertThrows(IllegalArgumentException.class,
                () -> productFacade.createProduct(command("-E", false, "4321", 0, null))).getMessage());
    }

    @Test
    void aWeighedProductCannotHavePresentations() {
        List<SavePresentationCommand> pack = List.of(new SavePresentationCommand("Bandeja", 2, new BigDecimal("60000"), null, null));

        assertEquals("Un producto por peso no puede tener presentaciones", assertThrows(IllegalArgumentException.class,
                () -> productFacade.createProduct(command("-P", true, null, 0, pack))).getMessage());
        assertFalse(productRepository.existsByStoreIdAndInternalCode(1L, tag + "-P"), "the product is not created either");

        ProductDto weighed = productFacade.createProduct(command("-Q", true, null, 0, null));
        assertThrows(IllegalArgumentException.class, () -> productFacade.createPresentation(weighed.id(), pack.get(0)));
    }

    @Test
    void theFlagChangesOnlyWhileTheProductHasNoStockAndAbsentFieldsKeepTheirValue() {
        ProductDto unmoved = productFacade.createProduct(command("-F", false, null, 0, null));
        String plu = plu();

        ProductDto weighed = productFacade.updateProduct(unmoved.id(), update(unmoved, true, plu));
        assertTrue(weighed.soldByWeight());
        assertEquals(plu, weighed.scalePlu());

        ProductDto kept = productFacade.updateProduct(unmoved.id(), update(weighed, null, null));
        assertTrue(kept.soldByWeight(), "an absent flag keeps the current one");
        assertEquals(plu, kept.scalePlu(), "an absent scale code keeps the current one");

        ProductDto cleared = productFacade.updateProduct(unmoved.id(), update(kept, null, " "));
        assertNull(cleared.scalePlu(), "a blank scale code removes it");

        ProductDto stocked = productFacade.createProduct(command("-G", false, null, 10, null));
        assertEquals("No se puede cambiar la venta por peso de un producto que ya tiene stock, ventas, compras o "
                        + "movimientos de inventario: crea otro producto",
                assertThrows(IllegalArgumentException.class,
                        () -> productFacade.updateProduct(stocked.id(), update(stocked, true, null))).getMessage());
    }

    @Test
    void anUnmovedProductWithPresentationsCannotBecomeWeighed() {
        ProductDto unit = productFacade.createProduct(command("-H", false, null, 0, null));
        productFacade.createPresentation(unit.id(),
                new SavePresentationCommand("Paquete x2", 2, new BigDecimal("40000"), null, null));

        assertEquals("Un producto por peso no puede tener presentaciones", assertThrows(IllegalArgumentException.class,
                () -> productFacade.updateProduct(unit.id(), update(unit, true, null))).getMessage());
    }
}
