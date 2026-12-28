package com.sciencebot.pos.sales;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.combos.ComboFacade;
import com.sciencebot.pos.combos.SaveComboCommand;
import com.sciencebot.pos.combos.SaveComboComponentCommand;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.SavePresentationCommand;
import com.sciencebot.pos.reports.ReportService;
import com.sciencebot.pos.users.CreateUserCommand;
import com.sciencebot.pos.users.UserFacade;
import jakarta.persistence.EntityNotFoundException;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A combo is sold as ONE line with its own price and tax, and moves the stock of every component. Real beans on H2. */
@SpringBootTest
class ComboSalesIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9950);
    private static final BigDecimal COMBO_PRICE = new BigDecimal("10000");

    @Autowired private SaleFacade saleFacade;
    @Autowired private ComboFacade comboFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private ReportService reportService;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private Long coffeeId;   // 4000, IVA 0, 50 in stock
    private Long cookiesId;  // 1000, IVA 19, 100 in stock
    private Long sixPackId;  // cookies x6
    private Long comboId;    // 2 coffees + 1 six-pack, 10000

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
        coffeeId = product("CF-" + storeId, "Café", categoryId, "4000", BigDecimal.ZERO);
        cookiesId = product("GL-" + storeId, "Galletas", categoryId, "1000", new BigDecimal("19"));
        sixPackId = productFacade.createPresentation(cookiesId,
                new SavePresentationCommand("Paquete x6", 6, new BigDecimal("5500"), null, null)).id();
        inventoryFacade.registerMovement(coffeeId, "ENTRY", 50, "stock inicial");
        inventoryFacade.registerMovement(cookiesId, "ENTRY", 100, "stock inicial");
        comboId = comboFacade.create(new SaveComboCommand("Combo Desayuno", COMBO_PRICE, null, List.of(
                new SaveComboComponentCommand(coffeeId, null, 2),
                new SaveComboComponentCommand(cookiesId, sixPackId, 1)))).id();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from sale_return_items where sale_return_id in (select id from sale_returns where store_id = ?)", storeId);
        jdbc.update("delete from sale_returns where store_id = ?", storeId);
        jdbc.update("delete from sale_item_components where sale_item_id in (select si.id from sale_items si "
                + "join sales s on s.id = si.sale_id where s.store_id = ?)", storeId);
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sales where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from combo_items where combo_id in (select id from combos where store_id = ?)", storeId);
        jdbc.update("delete from combos where store_id = ?", storeId);
        jdbc.update("delete from product_presentations where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private Long product(String code, String name, Long categoryId, String price, BigDecimal taxRate) {
        return productFacade.createProduct(new CreateProductCommand(code, null, name, categoryId, null,
                new BigDecimal("500"), new BigDecimal(price), 0, 0, null, null, taxRate, null)).id();
    }

    private int stock(Long productId) {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }

    private static CreateSaleItemCommand combo(Long comboId, int quantity) {
        return new CreateSaleItemCommand(null, null, quantity, null, comboId);
    }

    private SaleDto sell(CreateSaleItemCommand... items) {
        return saleFacade.registerSale(new CreateSaleCommand(null, new BigDecimal("10000000"), false, List.of(items), "CASH"));
    }

    @Test
    void aComboIsOneLineWithItsOwnPriceAndTaxAndMovesEveryComponent() {
        SaleDto sale = sell(combo(comboId, 2));

        assertEquals(1, sale.items().size());
        SaleItemDto line = sale.items().get(0);
        assertEquals(SaleItemType.COMBO, line.itemType());
        assertEquals(comboId, line.comboId());
        assertNull(line.productId());
        assertNull(line.serviceId());
        assertEquals("Combo Desayuno", line.productName());
        assertEquals(2, line.quantity());
        assertEquals(0, COMBO_PRICE.compareTo(line.unitPrice()));
        assertEquals(0, new BigDecimal("20000").compareTo(line.subtotal()));
        // The highest rate of its products (19), on the whole combo price: 20000 - 20000 / 1.19.
        assertEquals(0, new BigDecimal("19").compareTo(line.taxRate()));
        assertEquals(0, new BigDecimal("3193.28").compareTo(line.taxAmount()));
        assertEquals(0, new BigDecimal("20000").compareTo(sale.totalAmount()));
        assertEquals(46, stock(coffeeId));   // 2 combos x 2 coffees
        assertEquals(88, stock(cookiesId));  // 2 combos x 1 six-pack
    }

    @Test
    void theLineCarriesTheTaxTheAdministratorChoseForTheCombo() {
        Long exempt = comboFacade.create(new SaveComboCommand("Combo exento", COMBO_PRICE, BigDecimal.ZERO,
                List.of(new SaveComboComponentCommand(cookiesId, null, 3)))).id();

        SaleItemDto line = sell(combo(exempt, 1)).items().get(0);

        assertEquals(0, BigDecimal.ZERO.compareTo(line.taxRate()));
        assertEquals(0, BigDecimal.ZERO.compareTo(line.taxAmount()));
    }

    @Test
    void aComboMixesWithProductLinesOnTheSameTicket() {
        SaleDto sale = sell(combo(comboId, 1), new CreateSaleItemCommand(coffeeId, 1));

        assertEquals(2, sale.items().size());
        assertEquals(0, new BigDecimal("14000").compareTo(sale.totalAmount()));
        assertEquals(47, stock(coffeeId));
    }

    @Test
    void whenOneComponentIsShortTheWholeSaleIsRejectedAndNothingMoves() {
        sell(new CreateSaleItemCommand(cookiesId, 95)); // 5 cookies left: not enough for a six-pack

        assertThrows(IllegalArgumentException.class, () -> sell(combo(comboId, 1)));

        assertEquals(50, stock(coffeeId));
        assertEquals(5, stock(cookiesId));
    }

    @Test
    void anInactiveComboOrComponentCannotBeSold() {
        comboFacade.changeStatus(comboId, false);
        assertThrows(IllegalArgumentException.class, () -> sell(combo(comboId, 1)));

        comboFacade.changeStatus(comboId, true);
        productFacade.changePresentationStatus(cookiesId, sixPackId, false);
        assertThrows(IllegalArgumentException.class, () -> sell(combo(comboId, 1)));

        assertEquals(50, stock(coffeeId));
    }

    @Test
    void aLineNamesExactlyOneProductServiceOrCombo() {
        assertThrows(IllegalArgumentException.class,
                () -> sell(new CreateSaleItemCommand(coffeeId, null, 1, null, comboId)));
        assertEquals(50, stock(coffeeId));
    }

    @Test
    void returningCombosGivesBackEveryComponentAndRefundsTheLine() {
        SaleDto sale = sell(combo(comboId, 2));
        Long lineId = sale.items().get(0).id();

        SaleReturnDto back = saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("No lo quiso",
                List.of(new CreateSaleReturnItemCommand(lineId, 1))));

        assertEquals(0, COMBO_PRICE.compareTo(back.totalRefund()));
        assertEquals("Combo Desayuno", back.items().get(0).productName());
        assertEquals(48, stock(coffeeId));
        assertEquals(94, stock(cookiesId));
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerReturn(sale.id(),
                new CreateSaleReturnCommand("Otra", List.of(new CreateSaleReturnItemCommand(lineId, 2)))));
    }

    @Test
    void aReturnRestoresWhatWasSoldEvenIfTheComboChangedAfterwards() {
        SaleDto sale = sell(combo(comboId, 1));
        comboFacade.update(comboId, new SaveComboCommand("Combo Desayuno", COMBO_PRICE, null,
                List.of(new SaveComboComponentCommand(coffeeId, null, 1))));

        saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("Cambio",
                List.of(new CreateSaleReturnItemCommand(sale.items().get(0).id(), 1))));

        assertEquals(50, stock(coffeeId));
        assertEquals(100, stock(cookiesId));
    }

    @Test
    void aResendWithTheSameKeyIsTheSameSaleOnlyForTheSameCombo() {
        CreateSaleCommand ticket = new CreateSaleCommand(null, new BigDecimal("10000000"), false, List.of(combo(comboId, 1)), "CASH");
        SaleDto first = saleFacade.registerSale(ticket, "combo-key-" + storeId);

        assertEquals(first.id(), saleFacade.registerSale(ticket, "combo-key-" + storeId).id());
        assertEquals(48, stock(coffeeId));

        Long other = comboFacade.create(new SaveComboCommand("Otro", COMBO_PRICE, null,
                List.of(new SaveComboComponentCommand(coffeeId, null, 1)))).id();
        assertThrows(SaleAlreadyRegisteredException.class, () -> saleFacade.registerSale(
                new CreateSaleCommand(null, new BigDecimal("10000000"), false, List.of(combo(other, 1)), "CASH"),
                "combo-key-" + storeId));
    }

    @Test
    void productsSoldInsideCombosCountInTheReports() {
        sell(combo(comboId, 2), new CreateSaleItemCommand(coffeeId, 1));
        LocalDateTime from = LocalDateTime.now().minusDays(1);
        LocalDateTime to = LocalDateTime.now().plusDays(1);

        var top = reportService.getTopProductsReport(from, to, 10);
        assertEquals(5, top.stream().filter(t -> t.productId().equals(coffeeId)).findFirst().orElseThrow().quantitySold());
        assertEquals(12, top.stream().filter(t -> t.productId().equals(cookiesId)).findFirst().orElseThrow().quantitySold());

        var profit = reportService.getProfitabilityReport(from, to);
        // Same rule as loose lines: (list price - cost) x units. Coffee: (4000 - 500) x 5.
        assertEquals(0, new BigDecimal("17500").compareTo(profit.stream()
                .filter(p -> p.productId().equals(coffeeId)).findFirst().orElseThrow().profitAmount()));
    }

    // Probes from the independent verification of the feature (odd/tasks/combos.md, T5).

    @Test
    void anotherStoresComboCannotBeSold() {
        Long mine = comboId;
        TenantContext.setStoreId(STORE_IDS.incrementAndGet());
        assertThrows(EntityNotFoundException.class, () -> sell(combo(mine, 1)));
        TenantContext.setStoreId(storeId);
        assertEquals(50, stock(coffeeId));
    }

    @Test
    void aComboLineWithAPresentationIsRejectedAndNothingMoves() {
        assertThrows(IllegalArgumentException.class,
                () -> sell(new CreateSaleItemCommand(null, null, 1, sixPackId, comboId)));
        assertEquals(50, stock(coffeeId));
        assertEquals(100, stock(cookiesId));
    }

    @Test
    void partialReturnsOfAComboLineRefundExactlyTheLine() {
        SaleDto sale = sell(combo(comboId, 3));
        Long lineId = sale.items().get(0).id();
        BigDecimal refunded = BigDecimal.ZERO;
        for (int i = 0; i < 3; i++) {
            refunded = refunded.add(saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("x",
                    List.of(new CreateSaleReturnItemCommand(lineId, 1)))).totalRefund());
        }
        assertEquals(0, new BigDecimal("30000").compareTo(refunded));
        assertEquals(50, stock(coffeeId));
        assertEquals(100, stock(cookiesId));
    }

    @Test
    void theSameProductInTwoComboLinesAndALooseLineAddsUpInReports() {
        sell(combo(comboId, 1), combo(comboId, 1), new CreateSaleItemCommand(coffeeId, 2));
        assertEquals(44, stock(coffeeId));
        var top = reportService.getTopProductsReport(LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1), 10);
        assertEquals(6, top.stream().filter(t -> t.productId().equals(coffeeId)).findFirst().orElseThrow().quantitySold());
    }

    @Test
    void aHugeComboQuantityIsRejectedWithoutMovingStock() {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> sell(combo(comboId, Integer.MAX_VALUE)));
        assertEquals("La cantidad es demasiado grande para el combo Combo Desayuno", error.getMessage());
        assertEquals(50, stock(coffeeId));
        assertEquals(100, stock(cookiesId));
    }

    @Test
    void aProductLineSaleAndReturnStayAsBefore() {
        SaleDto sale = sell(new CreateSaleItemCommand(coffeeId, 2));
        SaleItemDto line = sale.items().get(0);
        assertEquals(SaleItemType.PRODUCT, line.itemType());
        assertNull(line.comboId());
        assertEquals(48, stock(coffeeId));
        SaleReturnDto returned = saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("x",
                List.of(new CreateSaleReturnItemCommand(line.id(), 2))));
        assertEquals(50, stock(coffeeId));
        assertEquals("Café", returned.items().get(0).productName());
    }
}
