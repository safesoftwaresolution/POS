package com.sciencebot.pos.promotions;

import com.sciencebot.pos.audit.AuditAction;
import com.sciencebot.pos.audit.AuditEntryDto;
import com.sciencebot.pos.audit.AuditFacade;
import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.SavePresentationCommand;
import com.sciencebot.pos.sales.CreateSaleCommand;
import com.sciencebot.pos.sales.CreateSaleItemCommand;
import com.sciencebot.pos.sales.SaleDto;
import com.sciencebot.pos.sales.SaleFacade;
import com.sciencebot.pos.sales.SaleItemDto;
import com.sciencebot.pos.users.CreateUserCommand;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fixed-price promotions of a product or one presentation: validity days, audit trail, and what a sale line keeps
 * (promotion name, promo price and the regular price it replaced). Real beans on H2.
 */
@SpringBootTest
class ProductPromotionIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9700);

    @Autowired private PromotionFacade promotionFacade;
    @Autowired private SaleFacade saleFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private AuditFacade auditFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private Long chiclesId;   // loose 2000
    private Long packId;      // pack x20 at 30000
    private Long otherId;     // another product, 5000

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 80000");
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        login("admin-" + storeId, "ADMINISTRATOR");
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        chiclesId = product("CH-" + storeId, "Chicles", categoryId, "2000");
        otherId = product("OT-" + storeId, "Otro", categoryId, "5000");
        packId = productFacade.createPresentation(chiclesId,
                new SavePresentationCommand("Paquete x20", 20, new BigDecimal("30000"), null, "XPK")).id();
        inventoryFacade.registerMovement(chiclesId, "ENTRY", 200, "stock inicial");
        inventoryFacade.registerMovement(otherId, "ENTRY", 50, "stock inicial");
        promotionFacade.setEnabled(true);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sales where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from product_promotions where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from product_presentations where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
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

    private Long product(String code, String name, Long categoryId, String price) {
        return productFacade.createProduct(new CreateProductCommand(code, null, name, categoryId, null,
                new BigDecimal("500"), new BigDecimal(price), 0, 0, null, null, BigDecimal.ZERO, null)).id();
    }

    private ProductPromotionDto promo(String name, Long productId, Long presentationId, String price, LocalDate from, int days) {
        return promotionFacade.createProductPromotion(
                new SaveProductPromotionCommand(name, productId, presentationId, new BigDecimal(price), from, days));
    }

    private SaleDto sell(Long productId, Long presentationId, int quantity, Long promotionId, String total) {
        return saleFacade.registerSale(new CreateSaleCommand(null, new BigDecimal("1000000"), false,
                List.of(new CreateSaleItemCommand(productId, null, quantity, presentationId, null, promotionId)),
                "CASH", null, total == null ? null : new BigDecimal(total), null, null, null));
    }

    private int stock(Long productId) {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    @Test
    void aPromotionForAPresentationKeepsItsDaysAndIsAudited() {
        LocalDate today = LocalDate.now();
        ProductPromotionDto created = promo("Preventa pack", chiclesId, packId, "25000", today, 10);

        assertEquals("Paquete x20", created.presentationName());
        assertEquals("Chicles", created.productName());
        assertEquals(today.plusDays(9), created.endsOn(), "10 days counting the first one");
        assertEquals(10, created.durationDays());
        assertTrue(created.validToday());

        promotionFacade.updateProductPromotion(created.id(),
                new SaveProductPromotionCommand("Preventa pack", chiclesId, packId, new BigDecimal("24000"), today, 5));
        promotionFacade.deleteProductPromotion(created.id());

        List<AuditEntryDto> history = auditFacade.history("PRODUCT_PROMOTION", created.id(), PageRequest.of(0, 10)).getContent();
        assertEquals(3, history.size());
        assertTrue(history.stream().map(AuditEntryDto::action).toList()
                .containsAll(List.of(AuditAction.CREATE, AuditAction.UPDATE, AuditAction.DELETE)));
        AuditEntryDto update = history.stream().filter(e -> e.action() == AuditAction.UPDATE).findFirst().orElseThrow();
        assertEquals("25000.00", update.changes().get("promoPrice").from());
        assertEquals("24000.00", update.changes().get("promoPrice").to());
        assertTrue(history.stream().allMatch(e -> e.username().equals("admin-" + storeId)));
    }

    @Test
    void invalidDataIsRefused() {
        LocalDate today = LocalDate.now();
        promo("Una", chiclesId, null, "1500", today, 3);

        assertThrows(IllegalArgumentException.class, () -> promo("una", chiclesId, null, "1500", today, 3), "name is unique ignoring case");
        assertThrows(IllegalArgumentException.class, () -> promo("Cero", chiclesId, null, "0", today, 3));
        assertThrows(IllegalArgumentException.class, () -> promo("Decimales", chiclesId, null, "10.555", today, 3));
        assertThrows(IllegalArgumentException.class, () -> promo("Sin dias", chiclesId, null, "1500", today, 0));
        assertThrows(IllegalArgumentException.class, () -> promo("Muchos", chiclesId, null, "1500", today, 367));
        assertThrows(IllegalArgumentException.class, () -> promo("Sin inicio", chiclesId, null, "1500", null, 3));
        assertThrows(IllegalArgumentException.class, () -> promo("Ajena", otherId, packId, "1500", today, 3),
                "the presentation belongs to another product");
    }

    @Test
    void theSaleLineTakesThePromoPriceAndKeepsWhatItUsed() {
        ProductPromotionDto promo = promo("Preventa pack", chiclesId, packId, "25000", LocalDate.now(), 7);

        SaleDto sale = sell(chiclesId, packId, 2, promo.id(), "50000");

        SaleItemDto line = sale.items().get(0);
        assertEquals(0, money("25000").compareTo(line.unitPrice()));
        assertEquals(0, money("50000").compareTo(line.subtotal()));
        assertEquals(promo.id(), line.productPromotionId());
        assertEquals("Preventa pack", line.promotionName());
        assertEquals(0, money("30000").compareTo(line.regularUnitPrice()));
        assertTrue(line.productName().contains("Paquete x20") && line.productName().contains("Preventa pack"));
        assertEquals(160, stock(chiclesId), "2 packs of 20 left the stock");

        // Deleting the promotion afterwards leaves the sale line as it was.
        promotionFacade.deleteProductPromotion(promo.id());
        SaleItemDto kept = saleFacade.getById(sale.id()).orElseThrow().items().get(0);
        assertEquals("Preventa pack", kept.promotionName());
        assertEquals(0, money("30000").compareTo(kept.regularUnitPrice()));
    }

    @Test
    void aLineWithoutPromotionKeepsTheRegularPriceAndNoPromotionData() {
        promo("Preventa pack", chiclesId, packId, "25000", LocalDate.now(), 7);

        SaleItemDto line = sell(chiclesId, packId, 1, null, "30000").items().get(0);

        assertEquals(0, money("30000").compareTo(line.unitPrice()));
        assertNull(line.productPromotionId());
        assertNull(line.promotionName());
        assertNull(line.regularUnitPrice());
    }

    @Test
    void aPromotionForTheLooseUnitDoesNotApplyToAPresentationAndViceVersa() {
        ProductPromotionDto loose = promo("Suelto", chiclesId, null, "1500", LocalDate.now(), 7);
        ProductPromotionDto pack = promo("Pack", chiclesId, packId, "25000", LocalDate.now(), 7);

        assertThrows(IllegalArgumentException.class, () -> sell(chiclesId, packId, 1, loose.id(), null));
        assertThrows(IllegalArgumentException.class, () -> sell(chiclesId, null, 1, pack.id(), null));
        assertThrows(IllegalArgumentException.class, () -> sell(otherId, null, 1, loose.id(), null));
        assertEquals(200, stock(chiclesId), "nothing moved");

        SaleItemDto line = sell(chiclesId, null, 3, loose.id(), "4500").items().get(0);
        assertEquals(0, money("1500").compareTo(line.unitPrice()));
        assertEquals(0, money("2000").compareTo(line.regularUnitPrice()));
    }

    @Test
    void outsideItsDaysOrWithTheSwitchOff_theSaleIsRefused() {
        ProductPromotionDto expired = promo("Vencida", chiclesId, null, "1500", LocalDate.now().minusDays(5), 3);
        ProductPromotionDto future = promo("Futura", chiclesId, null, "1500", LocalDate.now().plusDays(2), 3);
        ProductPromotionDto lastDay = promo("Ultimo dia", chiclesId, null, "1500", LocalDate.now().minusDays(2), 3);

        assertFalse(expired.validToday());
        assertFalse(future.validToday());
        assertTrue(lastDay.validToday(), "the last day still counts");
        assertThrows(IllegalArgumentException.class, () -> sell(chiclesId, null, 1, expired.id(), null));
        assertThrows(IllegalArgumentException.class, () -> sell(chiclesId, null, 1, future.id(), null));
        sell(chiclesId, null, 1, lastDay.id(), "1500");

        promotionFacade.setEnabled(false);
        assertThrows(IllegalArgumentException.class, () -> sell(chiclesId, null, 1, lastDay.id(), null));
    }

    @Test
    void thePosOnlyGetsThePromotionsValidToday_andNoneWhileTheSwitchIsOff() {
        promo("Vigente", chiclesId, null, "1500", LocalDate.now(), 3);
        promo("Vencida", chiclesId, null, "1500", LocalDate.now().minusDays(9), 3);

        assertEquals(List.of("Vigente"), promotionFacade.listProductPromotionsForPos().stream()
                .map(ProductPromotionDto::name).toList());
        assertEquals(2, promotionFacade.listProductPromotions().size(), "the administrator sees all of them");

        promotionFacade.setEnabled(false);
        assertTrue(promotionFacade.listProductPromotionsForPos().isEmpty());
    }

    @Test
    void aPromotionOfAnotherStoreIsNotFound() {
        ProductPromotionDto mine = promo("Mia", chiclesId, null, "1500", LocalDate.now(), 3);
        TenantContext.setStoreId(storeId + 1000);
        promotionFacade.setEnabled(true);

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> promotionFacade.deleteProductPromotion(mine.id()));
        assertThrows(jakarta.persistence.EntityNotFoundException.class,
                () -> promotionFacade.priceForSale(mine.id(), chiclesId, null));
    }

    @Test
    void aPromotionIdOnAServiceLineIsRefusedNotIgnored() {
        ProductPromotionDto promo = promo("Vigente", chiclesId, null, "1500", LocalDate.now(), 3);

        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(new CreateSaleCommand(null,
                new BigDecimal("100000"), false,
                List.of(new CreateSaleItemCommand(null, 999L, 1, null, null, promo.id())), "CASH")));
    }

    private ProductPromotionDto bundle(String name, int required, String groupPrice) {
        return promotionFacade.createProductPromotion(new SaveProductPromotionCommand(name, chiclesId, null,
                new BigDecimal(groupPrice), LocalDate.now(), 7, required));
    }

    @Test
    void aPromotionWithoutRequiredQuantityAppliesFromOneUnit() {
        assertEquals(1, promo("Suelta", chiclesId, null, "1500", LocalDate.now(), 3).requiredQuantity());
    }

    @Test
    void theRequiredQuantityMustSplitTheGroupPriceExactly() {
        assertThrows(IllegalArgumentException.class, () -> bundle("Cero", 0, "3000"));
        assertThrows(IllegalArgumentException.class, () -> bundle("Inexacta", 3, "10000"));
        assertEquals(2, bundle("Par", 2, "3000").requiredQuantity());
    }

    @Test
    void completeGroupsTakeTheGroupPriceAndTheRestGoesAtTheNormalPrice() {
        ProductPromotionDto pair = bundle("Dos por 3000", 2, "3000");

        SaleDto sale = saleFacade.registerSale(new CreateSaleCommand(null, new BigDecimal("1000000"), false,
                List.of(new CreateSaleItemCommand(chiclesId, null, 4, null, null, pair.id()),
                        new CreateSaleItemCommand(chiclesId, 1)),
                "CASH", null, money("8000"), null, null, null));

        assertEquals(0, money("8000").compareTo(sale.totalAmount()));
        SaleItemDto grouped = sale.items().stream().filter(i -> pair.id().equals(i.productPromotionId())).findFirst().orElseThrow();
        assertEquals(0, money("1500").compareTo(grouped.unitPrice()));
        assertEquals(0, money("6000").compareTo(grouped.subtotal()));
        assertEquals(195, stock(chiclesId));
    }

    @Test
    void anIncompleteGroupDoesNotGetThePrice() {
        ProductPromotionDto pair = bundle("Dos por 3000", 2, "3000");

        assertThrows(IllegalArgumentException.class, () -> sell(chiclesId, null, 1, pair.id(), null));
        assertThrows(IllegalArgumentException.class, () -> sell(chiclesId, null, 3, pair.id(), null));
        assertEquals(200, stock(chiclesId), "nothing moved");
    }
}
