package com.sciencebot.pos.sales;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.SavePresentationCommand;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A pack and a loose unit are two ways of selling ONE product: one stock, counted in loose units. Real beans on H2. */
@SpringBootTest
class PresentationSalesIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9800);
    private static final BigDecimal UNIT_PRICE = new BigDecimal("3000");
    private static final BigDecimal PACK_PRICE = new BigDecimal("50000");

    @Autowired private SaleFacade saleFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.sciencebot.pos.reports.ReportService reportService;

    private Long storeId;
    private String admin;
    private Long productId;
    private Long packId;

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 80000");
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        admin = "admin-" + storeId;
        userFacade.createUser(new CreateUserCommand("admin tester", admin, admin + "@test.local", "Password123", "ADMINISTRATOR", storeId));
        loginAs(admin);
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        productId = productFacade.createProduct(new CreateProductCommand("PK-1", null, "Chicles", categoryId, null,
                BigDecimal.valueOf(2000), UNIT_PRICE, 5, 0, null, null, BigDecimal.ZERO, null)).id();
        packId = productFacade.createPresentation(productId,
                new SavePresentationCommand("Paquete x20", 20, PACK_PRICE, null, "XPK")).id();
        inventoryFacade.registerMovement(productId, "ENTRY", 100, "stock inicial");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from sale_return_items where sale_return_id in (select id from sale_returns where store_id = ?)", storeId);
        jdbc.update("delete from sale_returns where store_id = ?", storeId);
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sales where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from product_presentations where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private static void loginAs(String username) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
    }

    private int stock() {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }

    private SaleDto sell(CreateSaleItemCommand... items) {
        return saleFacade.registerSale(new CreateSaleCommand(null, new BigDecimal("10000000"), false, List.of(items), "CASH"));
    }

    @Test
    void sellingPacksTakesTheirUnitsAndChargesThePackPriceSetByTheServer() {
        SaleDto sale = sell(new CreateSaleItemCommand(productId, null, 2, packId));

        SaleItemDto line = sale.items().get(0);
        assertEquals(2, line.quantity());
        assertEquals(40, line.units());
        assertEquals(packId, line.presentationId());
        assertEquals(0, PACK_PRICE.compareTo(line.unitPrice()));
        assertEquals(0, new BigDecimal("100000").compareTo(sale.totalAmount()));
        assertEquals("XPK", line.unitMeasureCode());
        assertTrue(line.productName().contains("Paquete x20"));
        assertEquals(60, stock());
    }

    @Test
    void looseUnitsAndPacksShareOneStock() {
        sell(new CreateSaleItemCommand(productId, 5));
        sell(new CreateSaleItemCommand(productId, null, 1, packId));

        assertEquals(75, stock());
    }

    @Test
    void aSaleWithoutPresentationBehavesAsBefore() {
        SaleItemDto line = sell(new CreateSaleItemCommand(productId, 3)).items().get(0);

        assertNull(line.presentationId());
        assertEquals(3, line.units());
        assertEquals(0, UNIT_PRICE.compareTo(line.unitPrice()));
        assertEquals(97, stock());
    }

    @Test
    void aPackIsRejectedWhenFewerUnitsThanItNeedsRemainAndNothingMoves() {
        sell(new CreateSaleItemCommand(productId, 85)); // 15 units left

        assertThrows(IllegalArgumentException.class, () -> sell(new CreateSaleItemCommand(productId, null, 1, packId)));

        assertEquals(15, stock());
    }

    @Test
    void anUnknownInactiveOrForeignPresentationIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> sell(new CreateSaleItemCommand(productId, null, 1, 987654321L)));

        productFacade.changePresentationStatus(productId, packId, false);
        assertThrows(IllegalArgumentException.class, () -> sell(new CreateSaleItemCommand(productId, null, 1, packId)));
        assertEquals(100, stock());
    }

    @Test
    void returningPacksPutsTheirUnitsBackAndCannotExceedWhatWasSold() {
        SaleDto sale = sell(new CreateSaleItemCommand(productId, null, 2, packId));
        Long lineId = sale.items().get(0).id();
        assertEquals(60, stock());

        saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("Se equivocó",
                List.of(new CreateSaleReturnItemCommand(lineId, 1))));
        assertEquals(80, stock(), "one pack back = 20 units");

        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("Otra",
                List.of(new CreateSaleReturnItemCommand(lineId, 2)))));
        assertEquals(80, stock());
    }

    @Test
    void theTopSellersReportCountsUnitsNotPacks() {
        sell(new CreateSaleItemCommand(productId, 5));               // 5 units
        sell(new CreateSaleItemCommand(productId, null, 2, packId)); // 2 packs = 40 units

        var top = reportService.getTopProductsReport(java.time.LocalDateTime.now().minusDays(1),
                java.time.LocalDateTime.now().plusDays(1), 10);

        assertEquals(45, top.stream().filter(t -> t.productId().equals(productId)).findFirst().orElseThrow().quantitySold());
    }

    @Test
    void concurrentPackSalesNeverOversell() throws Exception {
        // One earlier sale creates the store's default customer (concurrent FIRST sales race on creating it: not this feature).
        sell(new CreateSaleItemCommand(productId, 1));
        // 99 units = 4 packs (and 19 loose); 8 cashiers try to sell one pack each at the same time.
        int cashiers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(cashiers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < cashiers; i++) {
            Callable<Boolean> task = () -> {
                TenantContext.setStoreId(storeId);
                loginAs(admin);
                go.await();
                try {
                    sell(new CreateSaleItemCommand(productId, null, 1, packId));
                    return true;
                } catch (IllegalArgumentException e) {
                    return false;
                } finally {
                    SecurityContextHolder.clearContext();
                    TenantContext.clear();
                }
            };
            results.add(pool.submit(task));
        }
        go.countDown();
        int sold = 0;
        for (Future<Boolean> result : results) {
            if (result.get()) sold++;
        }
        pool.shutdown();

        assertEquals(4, sold, "exactly the packs the stock allows");
        assertEquals(19, stock(), "the leftover loose units, never negative");
    }
}
