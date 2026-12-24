package com.sciencebot.pos.sales;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.promotions.PromotionDto;
import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.promotions.SavePromotionCommand;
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
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A voucher is a promotion with a minimum purchase, a last day and blocked days; the sale records it. */
@SpringBootTest
class VoucherSalesIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9800);

    @Autowired private SaleFacade saleFacade;
    @Autowired private PromotionFacade promotionFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private SaleCorrectionFacade corrections;
    @Autowired private com.sciencebot.pos.cashregister.CashRegisterFacade cashRegister;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private Long rocketId; // 10000 each

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 90000");
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        String username = "admin-" + storeId;
        userFacade.createUser(new CreateUserCommand("Admin tester", username, username + "@test.local", "Password123",
                "ADMINISTRATOR", storeId));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        rocketId = productFacade.createProduct(new CreateProductCommand("VO-" + storeId, null, "Volcán", categoryId,
                null, new BigDecimal("500"), new BigDecimal("10000"), 0, 0, null, null, BigDecimal.ZERO, null)).id();
        inventoryFacade.registerMovement(rocketId, "ENTRY", 100, "stock inicial");
        promotionFacade.setEnabled(true);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from sale_correction_requests where store_id = ?", storeId);
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sales where store_id = ?", storeId);
        jdbc.update("delete from cash_session_totals where session_id in (select id from cash_sessions where store_id = ?)", storeId);
        jdbc.update("delete from cash_sessions where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from promotions where store_id = ?", storeId);
        jdbc.update("delete from settings where id = ?", storeId);
        jdbc.update("delete from customers where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private Long voucher(LocalDate validUntil, List<LocalDate> blockedDates) {
        return promotionFacade.create(new SavePromotionCommand("Bono 5.000", new BigDecimal("5000"),
                new BigDecimal("50000"), null, validUntil, blockedDates)).id();
    }

    private CreateSaleCommand ticket(int rockets, BigDecimal manualDiscount, Long promotion) {
        return new CreateSaleCommand(null, new BigDecimal("500000"), false,
                List.of(new CreateSaleItemCommand(rocketId, null, rockets)),
                "CASH", null, null, manualDiscount, null, promotion);
    }

    private String refusal(CreateSaleCommand command) {
        String message = assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(command)).getMessage();
        assertEquals(100, productFacade.getById(rocketId).orElseThrow().quantityAvailable());
        return message;
    }

    @Test
    void theVoucherIsSubtractedAndRecordedOnTheSale() {
        LocalDate today = LocalDate.now();
        Long id = voucher(today, List.of(today.plusDays(1)));

        SaleDto sale = saleFacade.registerSale(ticket(5, null, id));

        assertEquals(0, new BigDecimal("45000").compareTo(sale.totalAmount()));
        assertEquals("Bono 5.000", sale.voucherName());
        assertEquals("Bono 5.000", saleFacade.getById(sale.id()).orElseThrow().voucherName());
    }

    @Test
    void aPlainPromotionIsNotRecordedAsAVoucher() {
        Long id = promotionFacade.create(new SavePromotionCommand("Vecino", new BigDecimal("1000"))).id();

        assertNull(saleFacade.registerSale(ticket(5, null, id)).voucherName());
    }

    @Test
    void thePurchaseMustReachTheMinimum() {
        assertEquals("El bono Bono 5.000 aplica por compras desde $50.000",
                refusal(ticket(4, null, voucher(null, null))));
    }

    @Test
    void itIsNotReceivedOnABlockedDay() {
        assertEquals("El bono Bono 5.000 no es válido hoy",
                refusal(ticket(5, null, voucher(null, List.of(LocalDate.now())))));
    }

    @Test
    void itExpiresAfterItsLastDay() {
        LocalDate yesterday = LocalDate.now().minusDays(1);

        assertEquals("El bono Bono 5.000 venció el " + yesterday, refusal(ticket(5, null, voucher(yesterday, null))));
    }

    @Test
    void itIsNotReceivedBeforeItsFirstDay() {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        Long id = promotionFacade.create(new SavePromotionCommand("Bono 5.000", new BigDecimal("5000"),
                new BigDecimal("50000"), tomorrow, null, null)).id();

        assertEquals("El bono Bono 5.000 se recibe desde el " + tomorrow, refusal(ticket(5, null, id)));
    }

    @Test
    void itIsReceivedFromItsFirstDayOn() {
        LocalDate today = LocalDate.now();
        Long id = promotionFacade.create(new SavePromotionCommand("Bono 5.000", new BigDecimal("5000"),
                new BigDecimal("50000"), today, today, null)).id();

        assertEquals("Bono 5.000", saleFacade.registerSale(ticket(5, null, id)).voucherName());
    }

    @Test
    void theFirstDayNeedsAMinimumAndCannotFollowTheLast() {
        LocalDate today = LocalDate.now();

        assertThrows(IllegalArgumentException.class, () -> promotionFacade.create(new SavePromotionCommand(
                "Sin mínimo", new BigDecimal("5000"), null, today, null, null)));
        assertThrows(IllegalArgumentException.class, () -> promotionFacade.create(new SavePromotionCommand(
                "Al revés", new BigDecimal("5000"), new BigDecimal("50000"), today.plusDays(1), today, null)));
    }

    @Test
    void itDoesNotAddUpWithADiscount() {
        assertEquals("El bono no se combina con descuentos ni promociones",
                refusal(ticket(5, new BigDecimal("100"), voucher(null, null))));
    }

    @Test
    void aCorrectionCannotLeaveAVoucherSaleBelowItsMinimum() {
        cashRegister.open(new com.sciencebot.pos.cashregister.OpenCashSessionCommand(BigDecimal.ZERO));
        SaleDto sale = saleFacade.registerSale(ticket(6, null, voucher(null, null)));
        Long request = corrections.request(sale.id(), new RequestSaleCorrectionCommand(SaleCorrectionType.ITEMS, null,
                null, "no era eso", List.of(new CreateSaleItemCommand(rocketId, null, 4)))).id();

        String message = assertThrows(IllegalArgumentException.class,
                () -> corrections.approve(request, new ReviewSaleCorrectionCommand(null, null, null))).getMessage();

        assertEquals("El nuevo total no alcanza la compra mínima del bono: elimina la venta y regístrala de nuevo", message);
        assertEquals(0, new BigDecimal("55000").compareTo(saleFacade.getById(sale.id()).orElseThrow().totalAmount()));
    }

    @Test
    void theTermsAreSavedWithThePromotion() {
        LocalDate until = LocalDate.of(2027, 1, 15);
        List<LocalDate> blocked = List.of(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 31));
        LocalDate from = LocalDate.of(2026, 12, 20);
        promotionFacade.create(new SavePromotionCommand("Bono 5.000", new BigDecimal("5000"),
                new BigDecimal("50000"), from, until, blocked));

        PromotionDto saved = promotionFacade.list().promotions().get(0);

        assertEquals(from, saved.validFrom());

        assertEquals(0, new BigDecimal("50000").compareTo(saved.minPurchase()));
        assertEquals(until, saved.validUntil());
        assertEquals(blocked, saved.blockedDates());
    }

    @Test
    void daysAndExpiryNeedAMinimumPurchaseAboveTheValue() {
        assertThrows(IllegalArgumentException.class, () -> promotionFacade.create(new SavePromotionCommand(
                "Sin mínimo", new BigDecimal("5000"), null, null, LocalDate.now(), null)));
        assertThrows(IllegalArgumentException.class, () -> promotionFacade.create(new SavePromotionCommand(
                "Mínimo bajo", new BigDecimal("5000"), new BigDecimal("5000"), null, null, null)));
    }
}
