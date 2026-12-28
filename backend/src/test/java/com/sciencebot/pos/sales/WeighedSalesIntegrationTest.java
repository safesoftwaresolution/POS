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
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Selling by weight (weighed-products.md, RN-PESO-002/003/005): the line carries grams, the price is per kilo and the
 * charge is grams × price ÷ 1000 in whole pesos. Real beans on H2.
 */
@SpringBootTest
class WeighedSalesIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(64_000);
    private static final BigDecimal PRICE_PER_KILO = new BigDecimal("28500");

    @Autowired private SaleFacade saleFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.sciencebot.pos.reports.ReportService reportService;

    private Long storeId;
    private Long meatId;
    private Long riceId;

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 80000");
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        String admin = "admin-" + storeId;
        userFacade.createUser(new CreateUserCommand("admin tester", admin, admin + "@test.local", "Password123", "ADMINISTRATOR", storeId));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                admin, null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        meatId = productFacade.createProduct(new CreateProductCommand("CARNE-1", null, "Carne molida", categoryId, null,
                new BigDecimal("18000"), PRICE_PER_KILO, 1000, 0, null, null, BigDecimal.ZERO, null, null, null,
                true, null)).id();
        riceId = productFacade.createProduct(new CreateProductCommand("ARROZ-1", null, "Arroz", categoryId, null,
                new BigDecimal("2500"), new BigDecimal("3200"), 5, 0, null, null, BigDecimal.ZERO, null)).id();
        inventoryFacade.registerMovement(meatId, "ENTRY", 5000, "stock inicial");
        inventoryFacade.registerMovement(riceId, "ENTRY", 50, "stock inicial");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from sale_return_items where sale_return_id in (select id from sale_returns where store_id = ?)", storeId);
        jdbc.update("delete from sale_returns where store_id = ?", storeId);
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sales where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private int stock(Long productId) {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }

    private SaleDto sell(CreateSaleItemCommand... items) {
        return saleFacade.registerSale(new CreateSaleCommand(null, new BigDecimal("10000000"), false, List.of(items), "CASH"));
    }

    @Test
    void aWeighingIsChargedItsGramsAtThePricePerKiloInWholePesos() {
        SaleDto sale = sell(new CreateSaleItemCommand(meatId, 1350));

        SaleItemDto line = sale.items().get(0);
        assertTrue(line.soldByWeight());
        assertEquals(1350, line.quantity(), "the quantity is grams");
        assertEquals(1350, line.units(), "the stock moves the same grams");
        assertEquals(0, PRICE_PER_KILO.compareTo(line.unitPrice()), "the unit price is the price per kilo");
        assertEquals(0, new BigDecimal("38475").compareTo(line.subtotal()));
        assertEquals(0, new BigDecimal("38475").compareTo(sale.totalAmount()));
        assertEquals(3650, stock(meatId));
    }

    @Test
    void aTicketMixesWeighedAndUnitLinesAndTheUnitLineIsChargedAsBefore() {
        SaleDto sale = sell(new CreateSaleItemCommand(meatId, 333), new CreateSaleItemCommand(riceId, 3));

        SaleItemDto meat = sale.items().stream().filter(SaleItemDto::soldByWeight).findFirst().orElseThrow();
        SaleItemDto rice = sale.items().stream().filter(i -> !i.soldByWeight()).findFirst().orElseThrow();
        // 333 g × 28.500/kg = 9.490,5 → 9.491
        assertEquals(0, new BigDecimal("9491").compareTo(meat.subtotal()));
        assertEquals(3, rice.quantity());
        assertEquals(0, new BigDecimal("9600").compareTo(rice.subtotal()));
        assertEquals(0, new BigDecimal("19091").compareTo(sale.totalAmount()));
        assertEquals(47, stock(riceId));
    }

    @Test
    void aWeighingOutsideOneGramToOneHundredKilosIsRefusedAndNothingMoves() {
        assertEquals("El peso debe estar entre 1 g y 100 kg", assertThrows(IllegalArgumentException.class,
                () -> sell(new CreateSaleItemCommand(meatId, 100_001))).getMessage());
        assertEquals(5000, stock(meatId));
    }

    @Test
    void aWeighedProductIsNeverSoldInAPresentation() {
        assertEquals("Un producto por peso no se vende por presentación", assertThrows(IllegalArgumentException.class,
                () -> sell(new CreateSaleItemCommand(meatId, null, 500, 99L))).getMessage());
        assertEquals(5000, stock(meatId));
    }

    @Test
    void twoWeighingsOfOneProductShareItsStock() {
        assertThrows(RuntimeException.class,
                () -> sell(new CreateSaleItemCommand(meatId, 3000), new CreateSaleItemCommand(meatId, 2500)));
        assertEquals(5000, stock(meatId), "the whole sale is undone");

        sell(new CreateSaleItemCommand(meatId, 3000), new CreateSaleItemCommand(meatId, 2000));
        assertEquals(0, stock(meatId));
    }

    @Test
    void aReturnGivesBackGramsAndTheirShareOfTheCharge() {
        SaleDto sale = sell(new CreateSaleItemCommand(meatId, 1350));
        Long lineId = sale.items().get(0).id();

        SaleReturnDto first = saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("Sobró",
                List.of(new CreateSaleReturnItemCommand(lineId, 350))));
        assertEquals(0, new BigDecimal("9975").compareTo(first.totalRefund()), "350 g of 1.350 g charged 38.475");
        assertEquals(4000, stock(meatId));

        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerReturn(sale.id(),
                new CreateSaleReturnCommand("Otra", List.of(new CreateSaleReturnItemCommand(lineId, 1001)))));

        SaleReturnDto rest = saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("Resto",
                List.of(new CreateSaleReturnItemCommand(lineId, 1000))));
        assertEquals(0, new BigDecimal("38475").compareTo(first.totalRefund().add(rest.totalRefund())),
                "returning everything gives back exactly what was charged");
        assertEquals(5000, stock(meatId));
    }

    @Test
    void reportsCountTheGramsSoldAtPricesPerKilo() {
        sell(new CreateSaleItemCommand(meatId, 1350), new CreateSaleItemCommand(riceId, 3));
        var from = java.time.LocalDateTime.now().minusDays(1);
        var to = java.time.LocalDateTime.now().plusDays(1);

        var profit = reportService.getProfitabilityReport(from, to);
        // (28.500 − 18.000) per kilo × 1,35 kg = 14.175; rice (3.200 − 2.500) × 3 = 2.100
        // equals, not compareTo: the amounts keep 2 decimals, as before for unit products
        assertEquals(new BigDecimal("14175.00"), profit.stream()
                .filter(p -> p.productId().equals(meatId)).findFirst().orElseThrow().profitAmount());
        assertEquals(new BigDecimal("2100.00"), profit.stream()
                .filter(p -> p.productId().equals(riceId)).findFirst().orElseThrow().profitAmount());

        var top = reportService.getTopProductsReport(from, to, 10);
        var meat = top.stream().filter(t -> t.productId().equals(meatId)).findFirst().orElseThrow();
        assertTrue(meat.soldByWeight());
        assertEquals(1350, meat.quantitySold(), "grams");
        assertEquals(riceId, top.get(0).productId(), "3 units rank above 1,35 kg");
        assertFalse(top.get(0).soldByWeight());
    }

    @Test
    void aUnitLineIsNotMarkedAsWeighed() {
        assertFalse(sell(new CreateSaleItemCommand(riceId, 1)).items().get(0).soldByWeight());
    }
}
