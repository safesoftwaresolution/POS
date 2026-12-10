package com.sciencebot.pos.businesses;

import com.sciencebot.pos.businesses.internal.services.BusinessStockService;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The owner moves the stock of a branch without switching to it, and only of a branch that can operate. */
@SpringBootTest
@WithMockUser(username = "dueno", roles = "ADMINISTRATOR")
class BusinessStockMovementTest {

    private static final long MAIN = 73_001L;
    private static final long NORTH = 73_002L;
    private static final long PENDING = 73_003L;
    private static final long OTHER = 73_004L;

    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private JdbcClient jdbc;

    private final BusinessFacade businessFacade = mock(BusinessFacade.class);
    private final SubscriptionFacade subscriptionFacade = mock(SubscriptionFacade.class);
    private BusinessStockService service;

    @BeforeEach
    void setUp() {
        cleanUp();
        service = new BusinessStockService(businessFacade, inventoryFacade, productFacade, subscriptionFacade);
        when(businessFacade.findByOwnerUsername("dueno")).thenReturn(Optional.of(new BusinessDto(7L, "Mi Negocio", 5L, MAIN,
                BillingMode.SEPARATE_TAX_ID, CatalogMode.INDEPENDENT, 3,
                List.of(new BranchDto(MAIN, "Principal", "ACTIVE", true), new BranchDto(NORTH, "Norte", "ACTIVE", false),
                        new BranchDto(PENDING, "Sur", "PENDING_VERIFICATION", false)), null)));
        // A real user of the main store: the movement is recorded in another one.
        jdbc.sql("INSERT INTO users (username, password, email, full_name, role, active, email_verified, store_id, "
                        + "created_at, updated_at) VALUES ('dueno', 'x', 'dueno@mov.test', 'Dueno', 'ADMINISTRATOR', "
                        + "TRUE, TRUE, :s, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .param("s", MAIN).update();
        product(NORTH, "MOV-NORTH", 10);
        product(PENDING, "MOV-PENDING", 10);
        product(OTHER, "MOV-OTHER", 10);
        TenantContext.setStoreId(MAIN);
    }

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        jdbc.sql("DELETE FROM inventory_movements WHERE store_id IN (73001, 73002, 73003, 73004)").update();
        jdbc.sql("DELETE FROM products WHERE store_id IN (73001, 73002, 73003, 73004)").update();
        jdbc.sql("DELETE FROM users WHERE username = 'dueno'").update();
    }

    private void product(long storeId, String code, int quantity) {
        jdbc.sql("INSERT INTO products (store_id, internal_code, name, category_id, purchase_price, sale_price, "
                        + "quantity_available, min_stock, active, tax_rate, created_at, updated_at) "
                        + "VALUES (:s, :c, :c, 1, 1, 2, :q, 0, TRUE, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")
                .param("s", storeId).param("c", code).param("q", quantity).update();
    }

    private long id(String code) {
        return jdbc.sql("SELECT id FROM products WHERE internal_code = :c").param("c", code).query(Long.class).single();
    }

    private int stock(String code) {
        return jdbc.sql("SELECT quantity_available FROM products WHERE internal_code = :c")
                .param("c", code).query(Integer.class).single();
    }

    private BranchMovementCommand entry(long storeId, String code) {
        return new BranchMovementCommand(storeId, id(code), "ENTRY", 5, "Llegó mercancía");
    }

    @Test
    void movesTheStockOfTheBranch_recordsItThere_andKeepsTheSessionStore() {
        service.register("dueno", entry(NORTH, "MOV-NORTH"));

        assertEquals(15, stock("MOV-NORTH"));
        assertEquals(1, jdbc.sql("SELECT COUNT(*) FROM inventory_movements WHERE store_id = 73002 "
                        + "AND user_id = (SELECT id FROM users WHERE username = 'dueno')")
                .query(Integer.class).single());
        assertEquals(MAIN, TenantContext.getStoreId());
    }

    private String prices(String code) {
        return jdbc.sql("SELECT CAST(CAST(purchase_price AS INTEGER) AS VARCHAR) || '/' || CAST(CAST(sale_price AS INTEGER) AS VARCHAR) "
                        + "FROM products WHERE internal_code = :c")
                .param("c", code).query(String.class).single();
    }

    private BranchPriceCommand newPrices(long storeId, String code, int cost, int sale) {
        return new BranchPriceCommand(storeId, id(code), BigDecimal.valueOf(cost), BigDecimal.valueOf(sale));
    }

    @Test
    void changesThePricesInThatBranch_andKeepsTheSessionStore() {
        service.updatePrices("dueno", newPrices(NORTH, "MOV-NORTH", 1500, 2500));

        assertEquals("1500/2500", prices("MOV-NORTH"));
        assertEquals(MAIN, TenantContext.getStoreId());
    }

    @Test
    void rejectsASalePriceUnderTheCost() {
        BranchPriceCommand command = newPrices(NORTH, "MOV-NORTH", 3000, 2500);
        assertThrows(IllegalArgumentException.class, () -> service.updatePrices("dueno", command));
        assertEquals("1/2", prices("MOV-NORTH"));
        assertEquals(MAIN, TenantContext.getStoreId());
    }

    @Test
    void doesNotChangePricesOutsideTheBranch() {
        BranchPriceCommand foreignStore = newPrices(OTHER, "MOV-OTHER", 10, 20);
        assertThrows(AccessDeniedException.class, () -> service.updatePrices("dueno", foreignStore));
        BranchPriceCommand foreignProduct = newPrices(NORTH, "MOV-OTHER", 10, 20);
        assertThrows(RuntimeException.class, () -> service.updatePrices("dueno", foreignProduct));
        assertEquals("1/2", prices("MOV-OTHER"));
    }

    @Test
    void rejectsAStoreOutsideTheBusiness() {
        BranchMovementCommand command = entry(OTHER, "MOV-OTHER");
        assertThrows(AccessDeniedException.class, () -> service.register("dueno", command));
        assertEquals(10, stock("MOV-OTHER"));
    }

    @Test
    void rejectsAProductThatIsNotOfThatBranch_andRestoresTheSessionStore() {
        BranchMovementCommand command = entry(NORTH, "MOV-OTHER");
        assertThrows(RuntimeException.class, () -> service.register("dueno", command));
        assertEquals(10, stock("MOV-OTHER"));
        assertEquals(MAIN, TenantContext.getStoreId());
    }

    @Test
    void rejectsABranchThatDoesNotOperate() {
        BranchMovementCommand command = entry(PENDING, "MOV-PENDING");
        assertThrows(AccessDeniedException.class, () -> service.register("dueno", command));
        assertEquals(10, stock("MOV-PENDING"));
    }

    @Test
    void rejectsABranchWhoseSubscriptionIsReadOnly() {
        when(subscriptionFacade.isReadOnly(NORTH)).thenReturn(true);
        BranchMovementCommand command = entry(NORTH, "MOV-NORTH");
        assertThrows(AccessDeniedException.class, () -> service.register("dueno", command));
        assertEquals(10, stock("MOV-NORTH"));
    }
}
