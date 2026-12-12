package com.sciencebot.pos.sales;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.promotions.SavePromotionCommand;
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
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A fixed-amount promotion lowers the ticket total; the server takes its amount from the promotion. Real beans on H2. */
@SpringBootTest
class PromotionSalesIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9600);

    @Autowired private SaleFacade saleFacade;
    @Autowired private PromotionFacade promotionFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private Long coffeeId;   // 4000, IVA 0
    private Long cookiesId;  // 1000, IVA 19
    private Long promotionId; // 2000 off

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 80000");
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        login("admin-" + storeId, "ADMINISTRATOR");
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        coffeeId = product("CF-" + storeId, "Café", categoryId, "4000", BigDecimal.ZERO);
        cookiesId = product("GL-" + storeId, "Galletas", categoryId, "1000", new BigDecimal("19"));
        inventoryFacade.registerMovement(coffeeId, "ENTRY", 50, "stock inicial");
        inventoryFacade.registerMovement(cookiesId, "ENTRY", 50, "stock inicial");
        promotionId = promotionFacade.create(new SavePromotionCommand("Cliente frecuente", new BigDecimal("2000"))).id();
        promotionFacade.setEnabled(true);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sales where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from promotions where store_id in (?, ?)", storeId, storeId + 1000);
        jdbc.update("delete from settings where id in (?, ?)", storeId, storeId + 1000);
        jdbc.update("delete from customers where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private void login(String username, String role) {
        if (userFacade.findByUsername(username).isEmpty()) {
            userFacade.createUser(new CreateUserCommand(role + " tester", username, username + "@test.local", "Password123", role, storeId));
        }
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private Long product(String code, String name, Long categoryId, String price, BigDecimal taxRate) {
        return productFacade.createProduct(new CreateProductCommand(code, null, name, categoryId, null,
                new BigDecimal("500"), new BigDecimal(price), 0, 0, null, null, taxRate, null)).id();
    }

    private int stock(Long productId) {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }

    /** 2 coffees + 1 cookie = 9000 before discounts. */
    private CreateSaleCommand ticket(BigDecimal total, BigDecimal manualDiscount, Long promotion) {
        return new CreateSaleCommand(null, new BigDecimal("100000"), false, List.of(
                new CreateSaleItemCommand(coffeeId, null, 2),
                new CreateSaleItemCommand(cookiesId, null, 1)),
                "CASH", null, total, manualDiscount, null, promotion);
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    @Test
    void aPromotionLowersTheTotalAndIsSpreadOverTheLines() {
        SaleDto sale = saleFacade.registerSale(ticket(money("7000"), null, promotionId));

        assertEquals(0, money("7000").compareTo(sale.totalAmount()));
        assertEquals(0, money("2000").compareTo(sale.discountAmount()));
        BigDecimal spread = jdbc.queryForObject("select sum(discount_amount) from sale_items where sale_id = ?",
                BigDecimal.class, sale.id());
        assertEquals(0, money("2000").compareTo(spread));
        BigDecimal lines = sale.items().stream().map(SaleItemDto::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, money("7000").compareTo(lines));
        assertEquals(0, money("93000").compareTo(sale.cashChange()));
    }

    @Test
    void aPromotionAddsUpWithTheManualDiscount() {
        SaleDto sale = saleFacade.registerSale(ticket(money("6500"), money("500"), promotionId));

        assertEquals(0, money("6500").compareTo(sale.totalAmount()));
        assertEquals(0, money("2500").compareTo(sale.discountAmount()));
    }

    @Test
    void aSellerAppliesAPromotionEvenWithNoManualDiscountAllowed() {
        login("seller-" + storeId, "SELLER");

        SaleDto sale = saleFacade.registerSale(ticket(money("7000"), null, promotionId));
        assertEquals(0, money("7000").compareTo(sale.totalAmount()));

        // The seller's own discount is still capped (0% by default) on top of the promotion.
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> saleFacade.registerSale(ticket(money("6900"), money("100"), promotionId)));
        assertTrue(refused.getMessage().startsWith("Tu descuento máximo es 0%"));
    }

    @Test
    void withPromotionsTurnedOffTheSaleIsRefusedAndNothingMoves() {
        promotionFacade.setEnabled(false);

        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                () -> saleFacade.registerSale(ticket(money("7000"), null, promotionId)));
        assertEquals("Las promociones están apagadas en este local", refused.getMessage());
        assertEquals(50, stock(coffeeId));
        assertEquals(50, stock(cookiesId));
    }

    @Test
    void anotherStoresPromotionIsNotFound() {
        TenantContext.setStoreId(storeId + 1000);
        Long foreign = promotionFacade.create(new SavePromotionCommand("Ajena", new BigDecimal("100"))).id();
        TenantContext.setStoreId(storeId);

        assertThrows(EntityNotFoundException.class, () -> saleFacade.registerSale(ticket(null, null, foreign)));
        assertEquals(50, stock(coffeeId));
    }

    @Test
    void theWholeDiscountMustStayBelowTheTicketTotal() {
        Long huge = promotionFacade.create(new SavePromotionCommand("Todo gratis", new BigDecimal("9000"))).id();
        String message = "El descuento total debe ser menor que el total de la venta";

        assertEquals(message, assertThrows(IllegalArgumentException.class,
                () -> saleFacade.registerSale(ticket(null, null, huge))).getMessage());
        assertEquals(message, assertThrows(IllegalArgumentException.class,
                () -> saleFacade.registerSale(ticket(null, money("7000"), promotionId))).getMessage());
        assertEquals(50, stock(coffeeId));
    }

    @Test
    void theTotalTheCashierSawIncludesThePromotion() {
        assertThrows(SalePriceChangedException.class, () -> saleFacade.registerSale(ticket(money("9000"), null, promotionId)));
    }

    @Test
    void resendingTheSameKeyWithAPromotionIsTheSameSale() {
        SaleDto first = saleFacade.registerSale(ticket(money("7000"), null, promotionId), "promo-key-" + storeId);
        SaleDto again = saleFacade.registerSale(ticket(money("7000"), null, promotionId), "promo-key-" + storeId);

        assertEquals(first.id(), again.id());
        assertEquals(48, stock(coffeeId));
        // Same key without the promotion is another ticket.
        assertThrows(SaleAlreadyRegisteredException.class,
                () -> saleFacade.registerSale(ticket(money("9000"), null, null), "promo-key-" + storeId));
    }

    @Test
    void aSaleWithoutPromotionIsUnchanged() {
        SaleDto sale = saleFacade.registerSale(ticket(money("9000"), null, null));

        assertEquals(0, money("9000").compareTo(sale.totalAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(sale.discountAmount()));
    }
}
