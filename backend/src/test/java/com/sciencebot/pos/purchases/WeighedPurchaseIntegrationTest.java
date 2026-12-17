package com.sciencebot.pos.purchases;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.suppliers.CreateSupplierCommand;
import com.sciencebot.pos.suppliers.SupplierFacade;
import com.sciencebot.pos.users.CreateUserCommand;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Buying by weight (weighed-products.md, RN-PESO-006): grams at a cost per kilo; the product cost stays per kilo. */
@SpringBootTest
class WeighedPurchaseIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(65_000);

    @Autowired private PurchaseFacade purchaseFacade;
    @Autowired private SupplierFacade supplierFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private Long meatId;
    private Long riceId;
    private Long supplierId;

    @BeforeEach
    void setUp() {
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        String admin = "admin-" + storeId;
        userFacade.createUser(new CreateUserCommand("admin tester", admin, admin + "@test.local", "Password123", "ADMINISTRATOR", storeId));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                admin, null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        meatId = productFacade.createProduct(new CreateProductCommand("CARNE-1", null, "Carne de res", categoryId, null,
                new BigDecimal("17000"), new BigDecimal("28500"), 1000, 0, null, null, BigDecimal.ZERO, null, null, null,
                true, null)).id();
        riceId = productFacade.createProduct(new CreateProductCommand("ARROZ-1", null, "Arroz", categoryId, null,
                new BigDecimal("2500"), new BigDecimal("3200"), 5, 0, null, null, BigDecimal.ZERO, null)).id();
        supplierId = supplierFacade.createSupplier(new CreateSupplierCommand("Frigorífico " + storeId, "901" + storeId, "Luis",
                "f" + storeId + "@test.local", "3000000001", "Calle 2")).id();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from purchase_items where purchase_id in (select id from purchases where store_id = ?)", storeId);
        jdbc.update("delete from purchases where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from suppliers where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private PurchaseDto buy(CreatePurchaseItemCommand... items) {
        return purchaseFacade.registerPurchase(new CreatePurchaseCommand(supplierId, "F-" + System.nanoTime(), List.of(items)));
    }

    @Test
    void aWeighedPurchaseEntersItsGramsAndCostsThemAtTheCostPerKilo() {
        // 23,456 kg at 18.000/kg = 422.208
        PurchaseDto purchase = buy(new CreatePurchaseItemCommand(meatId, 23456, new BigDecimal("18000")));

        PurchaseItemDto line = purchase.items().get(0);
        assertTrue(line.soldByWeight());
        assertEquals(23456, line.quantity());
        assertEquals(23456, line.units());
        assertEquals(0, new BigDecimal("422208").compareTo(line.subtotal()));
        assertEquals(0, new BigDecimal("422208").compareTo(purchase.totalAmount()));
        assertEquals(23456, productFacade.getById(meatId).orElseThrow().quantityAvailable());
        assertEquals(0, new BigDecimal("18000").compareTo(productFacade.getById(meatId).orElseThrow().purchasePrice()),
                "the product cost stays per kilo");
    }

    @Test
    void aWeighedPurchaseLineGoesFromOneGramToOneHundredKilos() {
        assertEquals("El peso debe estar entre 1 g y 100 kg", assertThrows(IllegalArgumentException.class,
                () -> buy(new CreatePurchaseItemCommand(meatId, 100_001, new BigDecimal("18000")))).getMessage());
        assertEquals(0, productFacade.getById(meatId).orElseThrow().quantityAvailable());
    }

    @Test
    void aUnitPurchaseInTheSameInvoiceIsCostedAsBefore() {
        PurchaseDto purchase = buy(new CreatePurchaseItemCommand(meatId, 1500, new BigDecimal("18000")),
                new CreatePurchaseItemCommand(riceId, 10, new BigDecimal("2400")));

        PurchaseItemDto rice = purchase.items().stream().filter(i -> !i.soldByWeight()).findFirst().orElseThrow();
        assertFalse(rice.soldByWeight());
        assertEquals(0, new BigDecimal("24000").compareTo(rice.subtotal()));
        // 1,5 kg × 18.000 = 27.000, plus 24.000
        assertEquals(0, new BigDecimal("51000").compareTo(purchase.totalAmount()));
    }
}
