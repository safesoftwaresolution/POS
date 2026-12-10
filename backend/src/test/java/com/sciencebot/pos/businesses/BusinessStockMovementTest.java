package com.sciencebot.pos.businesses;

import com.sciencebot.pos.businesses.internal.services.BusinessStockService;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.subscriptions.SubscriptionFacade;
import com.sciencebot.pos.users.UserDto;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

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
    @Autowired private JdbcClient jdbc;
    @MockitoBean(extraInterfaces = org.springframework.security.core.userdetails.UserDetailsService.class)
    private UserFacade userFacade;

    private final BusinessFacade businessFacade = mock(BusinessFacade.class);
    private final SubscriptionFacade subscriptionFacade = mock(SubscriptionFacade.class);
    private BusinessStockService service;

    @BeforeEach
    void setUp() {
        cleanUp();
        service = new BusinessStockService(businessFacade, inventoryFacade, subscriptionFacade);
        when(businessFacade.findByOwnerUsername("dueno")).thenReturn(Optional.of(new BusinessDto(7L, "Mi Negocio", 5L, MAIN,
                BillingMode.SEPARATE_TAX_ID, CatalogMode.INDEPENDENT, 3,
                List.of(new BranchDto(MAIN, "Principal", "ACTIVE", true), new BranchDto(NORTH, "Norte", "ACTIVE", false),
                        new BranchDto(PENDING, "Sur", "PENDING_VERIFICATION", false)), null)));
        UserDto owner = mock(UserDto.class);
        when(owner.id()).thenReturn(501L);
        when(userFacade.findByUsername("dueno")).thenReturn(Optional.of(owner));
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
        assertEquals(1, jdbc.sql("SELECT COUNT(*) FROM inventory_movements WHERE store_id = 73002 AND user_id = 501")
                .query(Integer.class).single());
        assertEquals(MAIN, TenantContext.getStoreId());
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
