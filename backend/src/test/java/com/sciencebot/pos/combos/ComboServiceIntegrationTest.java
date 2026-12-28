package com.sciencebot.pos.combos;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.SavePresentationCommand;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Building combos from products and presentations of the store. Real beans on H2. */
@SpringBootTest
class ComboServiceIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9900);

    @Autowired private ComboFacade comboFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private Long coffeeId;      // 4000, IVA 0
    private Long cookiesId;     // 1000 each, IVA 19
    private Long sixPackId;     // cookies x6 for 5500

    @BeforeEach
    void setUp() {
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        coffeeId = product("CF-" + storeId, "Café", categoryId, "4000", BigDecimal.ZERO);
        cookiesId = product("GL-" + storeId, "Galletas", categoryId, "1000", new BigDecimal("19"));
        sixPackId = productFacade.createPresentation(cookiesId,
                new SavePresentationCommand("Paquete x6", 6, new BigDecimal("5500"), null, null)).id();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from combo_items where combo_id in (select id from combos where store_id = ?)", storeId);
        jdbc.update("delete from combos where store_id = ?", storeId);
        jdbc.update("delete from product_presentations where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        TenantContext.clear();
    }

    private Long product(String code, String name, Long categoryId, String price, BigDecimal taxRate) {
        return productFacade.createProduct(new CreateProductCommand(code, null, name, categoryId, null,
                new BigDecimal("500"), new BigDecimal(price), 0, 0, null, null, taxRate, null)).id();
    }

    private static SaveComboCommand breakfast(BigDecimal taxRate, SaveComboComponentCommand... components) {
        return new SaveComboCommand("Combo Desayuno", new BigDecimal("8000"), taxRate, List.of(components));
    }

    private SaveComboComponentCommand coffee(int quantity) {
        return new SaveComboComponentCommand(coffeeId, null, quantity);
    }

    private SaveComboComponentCommand sixPack(int quantity) {
        return new SaveComboComponentCommand(cookiesId, sixPackId, quantity);
    }

    @Test
    void aComboJoinsProductsAndPresentationsWithItsOwnPrice() {
        ComboDto combo = comboFacade.create(breakfast(null, coffee(2), sixPack(1)));

        assertEquals("Combo Desayuno", combo.name());
        assertEquals(0, new BigDecimal("8000").compareTo(combo.salePrice()));
        assertTrue(combo.active());
        assertTrue(combo.sellable());
        assertEquals(2, combo.components().size());

        ComboComponentDto coffeeLine = combo.components().get(0);
        assertEquals("Café", coffeeLine.productName());
        assertNull(coffeeLine.presentationId());
        assertEquals(2, coffeeLine.unitsPerCombo());

        ComboComponentDto packLine = combo.components().get(1);
        assertEquals(sixPackId, packLine.presentationId());
        assertEquals("Paquete x6", packLine.presentationName());
        assertEquals(6, packLine.unitsPerCombo());
        // 2 coffees at 4000 + 1 six-pack at 5500, bought one by one.
        assertEquals(0, new BigDecimal("13500").compareTo(combo.regularPrice()));
    }

    @Test
    void withoutATaxRateTheComboTakesTheHighestOfItsProducts() {
        ComboDto combo = comboFacade.create(breakfast(null, coffee(1), sixPack(1)));

        assertEquals(0, new BigDecimal("19").compareTo(combo.taxRate()));
    }

    @Test
    void theAdministratorChoosesTheComboTaxRateAmongZeroFiveAndNineteen() {
        assertEquals(0, new BigDecimal("5").compareTo(comboFacade.create(breakfast(new BigDecimal("5"), coffee(1), sixPack(1))).taxRate()));

        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(breakfast(new BigDecimal("10"), coffee(1))));
    }

    @Test
    void aComboNeedsANamePriceAndValidDistinctComponents() {
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(
                new SaveComboCommand(" ", new BigDecimal("8000"), null, List.of(coffee(1)))));
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(
                new SaveComboCommand("Combo", BigDecimal.ZERO, null, List.of(coffee(1)))));
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(
                new SaveComboCommand("Combo", new BigDecimal("8000"), null, List.of())));
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(breakfast(null, coffee(0))));
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(breakfast(null, coffee(1), coffee(2))));
        assertTrue(comboFacade.list().isEmpty());
    }

    @Test
    void inactiveProductsPresentationsOrPresentationsOfAnotherProductAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(breakfast(null,
                new SaveComboComponentCommand(coffeeId, sixPackId, 1))));

        productFacade.changePresentationStatus(cookiesId, sixPackId, false);
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(breakfast(null, sixPack(1))));

        productFacade.changeStatus(coffeeId, false);
        assertThrows(IllegalArgumentException.class, () -> comboFacade.create(breakfast(null, coffee(1))));
    }

    /** weighed-products.md, RN-PESO-010: a combo has a fixed price, a weighing does not. */
    @Test
    void aWeighedProductCannotGoInACombo() {
        Long categoryId = productFacade.getById(coffeeId).orElseThrow().categoryId();
        Long meatId = productFacade.createProduct(new CreateProductCommand("CARNE-C", null, "Carne molida", categoryId,
                null, new BigDecimal("18000"), new BigDecimal("28500"), 0, 0, null, null, BigDecimal.ZERO, null, null,
                null, true, null)).id();

        assertEquals("El producto Carne molida se vende por peso y no puede ir en un combo",
                assertThrows(IllegalArgumentException.class, () -> comboFacade.create(breakfast(null,
                        new SaveComboComponentCommand(meatId, null, 1)))).getMessage());
    }

    /** Otherwise selling the combo would move grams at a fixed price. */
    @Test
    void aProductInAComboCannotBecomeWeighed() {
        comboFacade.create(breakfast(null, coffee(1)));
        var coffee = productFacade.getById(coffeeId).orElseThrow();

        assertEquals("El producto " + coffee.name() + " está en un combo: quítalo del combo antes de venderlo por peso",
                assertThrows(IllegalArgumentException.class, () -> productFacade.updateProduct(coffeeId,
                        new com.sciencebot.pos.products.UpdateProductCommand(coffee.name(), null, coffee.categoryId(),
                                null, coffee.purchasePrice(), coffee.salePrice(), null, coffee.minStock(), null,
                                coffee.taxRate(), null, true, null))).getMessage());
        assertFalse(productFacade.getById(coffeeId).orElseThrow().soldByWeight());
    }

    @Test
    void editingReplacesNamePriceTaxAndComponents() {
        ComboDto combo = comboFacade.create(breakfast(null, coffee(2), sixPack(1)));

        ComboDto edited = comboFacade.update(combo.id(), new SaveComboCommand("Combo Café", new BigDecimal("3500"),
                BigDecimal.ZERO, List.of(coffee(1))));

        assertEquals("Combo Café", edited.name());
        assertEquals(0, BigDecimal.ZERO.compareTo(edited.taxRate()));
        assertEquals(1, edited.components().size());
        assertEquals(1, comboFacade.getById(combo.id()).orElseThrow().components().size());
    }

    @Test
    void thePosOnlyOffersActiveCombosWhoseProductsAreAllActive() {
        ComboDto withCookies = comboFacade.create(breakfast(null, coffee(1), sixPack(1)));
        ComboDto onlyCoffee = comboFacade.create(new SaveComboCommand("Dos cafés", new BigDecimal("7000"), null, List.of(coffee(2))));
        assertEquals(2, comboFacade.listForPos().size());

        comboFacade.changeStatus(onlyCoffee.id(), false);
        productFacade.changePresentationStatus(cookiesId, sixPackId, false);

        assertTrue(comboFacade.listForPos().isEmpty());
        // The administrator still sees both, and why the first one cannot be sold.
        List<ComboDto> all = comboFacade.list();
        assertEquals(2, all.size());
        ComboDto stale = comboFacade.getById(withCookies.id()).orElseThrow();
        assertTrue(stale.active());
        assertFalse(stale.sellable());
        assertFalse(stale.components().get(1).active());
    }

    @Test
    void anotherStoreCannotSeeOrChangeTheCombo() {
        ComboDto combo = comboFacade.create(breakfast(null, coffee(1)));

        TenantContext.setStoreId(storeId + 10_000);
        assertTrue(comboFacade.getById(combo.id()).isEmpty());
        assertTrue(comboFacade.list().isEmpty());
        assertThrows(EntityNotFoundException.class, () -> comboFacade.changeStatus(combo.id(), false));
        TenantContext.setStoreId(storeId);

        assertTrue(comboFacade.getById(combo.id()).orElseThrow().active());
    }
}
