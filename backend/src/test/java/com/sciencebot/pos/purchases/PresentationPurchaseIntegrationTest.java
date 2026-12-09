package com.sciencebot.pos.purchases;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.SavePresentationCommand;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Buying a pack brings its loose units into the one stock counter and keeps the product cost per loose unit. */
@SpringBootTest
class PresentationPurchaseIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9900);

    @Autowired private PurchaseFacade purchaseFacade;
    @Autowired private SupplierFacade supplierFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private Long productId;
    private Long packId;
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
        productId = productFacade.createProduct(new CreateProductCommand("PP-1", null, "Chicles", categoryId, null,
                BigDecimal.valueOf(2000), BigDecimal.valueOf(3000), 5, 0, null, null, BigDecimal.ZERO, null)).id();
        packId = productFacade.createPresentation(productId,
                new SavePresentationCommand("Paquete x20", 20, new BigDecimal("50000"), null, null)).id();
        supplierId = supplierFacade.createSupplier(new CreateSupplierCommand("Proveedor " + storeId, "900" + storeId, "Ana",
                "p" + storeId + "@test.local", "3000000000", "Calle 1")).id();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from purchase_items where purchase_id in (select id from purchases where store_id = ?)", storeId);
        jdbc.update("delete from purchases where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from product_presentations where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from suppliers where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private CreatePurchaseCommand purchase(String invoice, CreatePurchaseItemCommand... items) {
        return new CreatePurchaseCommand(supplierId, invoice, List.of(items));
    }

    private int stock() {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }

    @Test
    void aPackPurchaseEntersItsUnitsAndKeepsTheCostPerUnit() {
        PurchaseDto result = purchaseFacade.registerPurchase(purchase("F-1",
                new CreatePurchaseItemCommand(productId, 3, new BigDecimal("30000"), null, null, packId)));

        assertEquals(60, stock());
        PurchaseItemDto line = result.items().get(0);
        assertEquals(3, line.quantity());
        assertEquals(60, line.units());
        assertEquals(packId, line.presentationId());
        assertEquals("Paquete x20", line.presentationName());
        // the invoice total is what the supplier charges: 3 packs x 30.000
        assertEquals(0, new BigDecimal("90000").compareTo(result.totalAmount()));
        // the product cost stays per loose unit: 30.000 / 20
        assertEquals(0, new BigDecimal("1500").compareTo(productFacade.getById(productId).orElseThrow().purchasePrice()));
    }

    @Test
    void aLoosePurchaseStillWorksAndCountsUnitsAsQuantity() {
        PurchaseDto result = purchaseFacade.registerPurchase(purchase("F-2",
                new CreatePurchaseItemCommand(productId, 7, new BigDecimal("1600"))));

        assertEquals(7, stock());
        assertEquals(7, result.items().get(0).units());
        assertNull(result.items().get(0).presentationId());
    }

    @Test
    void theCostPerUnitRoundsToTwoDecimals() {
        Long trio = productFacade.createPresentation(productId,
                new SavePresentationCommand("Trio", 3, new BigDecimal("9000"), null, null)).id();

        purchaseFacade.registerPurchase(purchase("F-3",
                new CreatePurchaseItemCommand(productId, 1, new BigDecimal("8000"), null, null, trio)));

        assertEquals(3, stock());
        assertEquals(0, new BigDecimal("2666.67").compareTo(productFacade.getById(productId).orElseThrow().purchasePrice()));
    }

    @Test
    void anInactivePresentationCannotBePurchasedAndNothingEnters() {
        productFacade.changePresentationStatus(productId, packId, false);

        assertThrows(IllegalArgumentException.class, () -> purchaseFacade.registerPurchase(purchase("F-4",
                new CreatePurchaseItemCommand(productId, 1, new BigDecimal("30000"), null, null, packId))));
        assertEquals(0, stock());
    }

    @Test
    void aPresentationOfAnotherProductIsRejected() {
        Long categoryId = categoryFacade.listAll().get(0).id();
        Long other = productFacade.createProduct(new CreateProductCommand("PP-2", null, "Otro", categoryId, null,
                BigDecimal.valueOf(2000), BigDecimal.valueOf(3000), 5, 0, null, null, BigDecimal.ZERO, null)).id();

        assertThrows(IllegalArgumentException.class, () -> purchaseFacade.registerPurchase(purchase("F-5",
                new CreatePurchaseItemCommand(other, 1, new BigDecimal("30000"), null, null, packId))));
        assertEquals(0, productFacade.getById(other).orElseThrow().quantityAvailable());
    }
}
