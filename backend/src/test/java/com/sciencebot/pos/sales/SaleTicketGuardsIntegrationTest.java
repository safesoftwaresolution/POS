package com.sciencebot.pos.sales;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A sale is only recorded as the cashier saw it: same ticket on a retry, same total on screen. */
@SpringBootTest
class SaleTicketGuardsIntegrationTest {

    private static final Long STORE = 9902L;

    @Autowired private SaleFacade saleFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long productId;

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 90000");
        TenantContext.setStoreId(STORE);
        userFacade.createUser(new CreateUserCommand("g", "guards", "guards@test.local", "Password123", "ADMINISTRATOR", STORE));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "guards", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
        productId = productFacade.createProduct(new CreateProductCommand("GD-1", null, "Guarded",
                categoryFacade.listAll().get(0).id(), null, BigDecimal.valueOf(500), BigDecimal.valueOf(1000),
                0, 0, null, null, BigDecimal.ZERO, null)).id();
        inventoryFacade.registerMovement(productId, "ENTRY", 20, "stock");
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", STORE);
        for (String table : new String[] {"sales", "audit_log", "inventory_movements", "customers", "products", "users"}) {
            jdbc.update("delete from " + table + " where store_id = ?", STORE);
        }
    }

    private CreateSaleCommand sale(int quantity, String method, String shownTotal) {
        return new CreateSaleCommand(null, BigDecimal.valueOf(50000), false,
                List.of(new CreateSaleItemCommand(productId, quantity)), method, null,
                shownTotal == null ? null : new BigDecimal(shownTotal));
    }

    @Test
    void aRetryOfTheSameTicketReturnsTheSaleAlreadyRecorded() {
        SaleDto first = saleFacade.registerSale(sale(2, "CASH", "2000"), "key-same");

        assertEquals(first.id(), saleFacade.registerSale(sale(2, "CASH", "2000"), "key-same").id());
    }

    @Test
    void theSameKeyWithAnotherTicketIsRefusedNamingTheSaleAlreadyRecorded() {
        SaleDto first = saleFacade.registerSale(sale(1, "CASH", "1000"), "key-changed");

        SaleAlreadyRegisteredException refused = assertThrows(SaleAlreadyRegisteredException.class,
                () -> saleFacade.registerSale(sale(3, "CASH", "3000"), "key-changed"));
        assertTrue(refused.getMessage().contains(first.invoiceNumber()));
        assertThrows(SaleAlreadyRegisteredException.class,
                () -> saleFacade.registerSale(sale(1, "CARD", "1000"), "key-changed"));
    }

    @Test
    void aTotalDifferentFromTheOneOnScreenIsRefused() {
        SalePriceChangedException refused = assertThrows(SalePriceChangedException.class,
                () -> saleFacade.registerSale(sale(1, "CASH", "5000"), null));

        assertTrue(refused.getMessage().contains("1000"));
    }

    @Test
    void aClientThatSendsNoTotalIsNotChecked() {
        assertEquals(0, new BigDecimal("1000").compareTo(saleFacade.registerSale(sale(1, "CASH", null), null).totalAmount()));
    }
}
