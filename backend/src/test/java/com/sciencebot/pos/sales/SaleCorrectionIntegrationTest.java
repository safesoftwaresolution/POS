package com.sciencebot.pos.sales;

import com.sciencebot.pos.cashregister.CashRegisterFacade;
import com.sciencebot.pos.cashregister.CloseCashSessionCommand;
import com.sciencebot.pos.cashregister.OpenCashSessionCommand;
import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.combos.ComboFacade;
import com.sciencebot.pos.combos.SaveComboCommand;
import com.sciencebot.pos.combos.SaveComboComponentCommand;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.credit.CreditFacade;
import com.sciencebot.pos.customers.CreateCustomerCommand;
import com.sciencebot.pos.customers.CustomerFacade;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A cashier asks for a correction, an administrator applies it, only while the sale's cash session is open. */
@SpringBootTest
class SaleCorrectionIntegrationTest {

    private static final Long STORE = 9903L;

    @Autowired private SaleFacade saleFacade;
    @Autowired private com.sciencebot.pos.promotions.PromotionFacade promotionFacade;
    @Autowired private SaleCorrectionFacade corrections;
    @Autowired private CashRegisterFacade cashRegister;
    @Autowired private CreditFacade creditFacade;
    @Autowired private CustomerFacade customerFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private ComboFacade comboFacade;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.sciencebot.pos.billing.internal.services.InvoiceService invoices;

    private Long productId;
    private Long sessionId;
    private Long ana;
    private Long luis;

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 90000");
        seedPaymentMethods();
        TenantContext.setStoreId(STORE);
        userFacade.createUser(new CreateUserCommand("c", "corrections", "corr@test.local", "Password123", "ADMINISTRATOR", STORE));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "corrections", null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
        productId = productFacade.createProduct(new CreateProductCommand("CR-1", null, "Corrected",
                categoryFacade.listAll().get(0).id(), null, BigDecimal.valueOf(500), BigDecimal.valueOf(1000),
                0, 0, null, null, BigDecimal.ZERO, null)).id();
        inventoryFacade.registerMovement(productId, "ENTRY", 20, "stock");
        ana = customerFacade.getOrCreateCustomer(new CreateCustomerCommand("Ana", "1001", null, null, null)).id();
        luis = customerFacade.getOrCreateCustomer(new CreateCustomerCommand("Luis", "1002", null, null, null)).id();
        sessionId = cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO)).id();
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        jdbc.update("delete from sale_correction_requests where store_id = ?", STORE);
        jdbc.update("delete from sale_item_components where sale_item_id in (select si.id from sale_items si "
                + "join sales s on s.id = si.sale_id where s.store_id = ?)", STORE);
        jdbc.update("delete from sale_payments where sale_id in (select id from sales where store_id = ?)", STORE);
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", STORE);
        jdbc.update("delete from cash_session_totals where session_id in (select id from cash_sessions where store_id = ?)", STORE);
        jdbc.update("delete from combo_items where combo_id in (select id from combos where store_id = ?)", STORE);
        jdbc.update("delete from combos where store_id = ?", STORE);
        jdbc.update("delete from product_promotions where store_id = ?", STORE);
        jdbc.update("delete from settings where id = ?", STORE);
        for (String table : new String[] {"sales", "cash_sessions", "credit_movements", "credit_accounts", "audit_log",
                "inventory_movements", "customers", "products", "users"}) {
            jdbc.update("delete from " + table + " where store_id = ?", STORE);
        }
    }

    private SaleDto sell(Long customerId, String method) {
        return saleFacade.registerSale(new CreateSaleCommand(customerId, BigDecimal.valueOf(50000), false,
                List.of(new CreateSaleItemCommand(productId, 2)), method, null, null), null);
    }

    private SaleCorrectionDto ask(SaleDto sale, SaleCorrectionType type, String method, Long customerId) {
        return corrections.request(sale.id(), new RequestSaleCorrectionCommand(type, method, customerId, "me equivoqué"));
    }

    private static ReviewSaleCorrectionCommand asRequested() {
        return new ReviewSaleCorrectionCommand(null, null, null);
    }

    private int stock() {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }

    private BigDecimal debt(Long customerId) {
        return creditFacade.getAccount(customerId).balance();
    }

    private static void assertMoney(int expected, BigDecimal actual) {
        assertEquals(0, BigDecimal.valueOf(expected).compareTo(actual), () -> "was " + actual);
    }

    @Test
    void aRequestChangesNothingUntilItIsApproved() {
        SaleDto sale = sell(ana, "CASH");

        ask(sale, SaleCorrectionType.VOID, null, null);

        SaleDto after = saleFacade.getById(sale.id()).orElseThrow();
        assertTrue(after.correctionPending());
        assertEquals(false, after.voided());
        assertEquals(18, stock());
        assertEquals(1, corrections.list(SaleCorrectionStatus.PENDING, PageRequest.of(0, 10)).getTotalElements());
    }

    @Test
    void anApprovedVoidReturnsTheStockAndLeavesTheCashCount() {
        SaleDto sale = sell(ana, "CASH");

        corrections.approve(ask(sale, SaleCorrectionType.VOID, null, null).id(), asRequested());

        assertTrue(saleFacade.getById(sale.id()).orElseThrow().voided());
        assertEquals(20, stock());
        assertMoney(0, cashRegister.current().orElseThrow().expectedCash());
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerReturn(sale.id(),
                new CreateSaleReturnCommand("x", List.of(new CreateSaleReturnItemCommand(sale.items().get(0).id(), 1)))));
    }

    @Test
    void theAdministratorMayApproveAnotherPaymentMethodThanTheRequestedOne() {
        SaleDto sale = sell(ana, "CASH");
        Long id = ask(sale, SaleCorrectionType.PAYMENT_METHOD, "NEQUI", null).id();

        SaleCorrectionDto approved = corrections.approve(id, new ReviewSaleCorrectionCommand("CARD", null, "era tarjeta"));

        assertEquals(SaleCorrectionStatus.APPROVED, approved.status());
        assertEquals("CARD", saleFacade.getById(sale.id()).orElseThrow().paymentMethod());
    }

    @Test
    void correctingASplitSaleKeepsItsPartsInTheAuditTrail() {
        SaleDto sale = saleFacade.registerSale(new CreateSaleCommand(null, BigDecimal.valueOf(500), false,
                List.of(new CreateSaleItemCommand(productId, 2)), "CASH", null, null, null,
                List.of(new SalePaymentCommand("CASH", BigDecimal.valueOf(500)),
                        new SalePaymentCommand("NEQUI", BigDecimal.valueOf(700)),
                        new SalePaymentCommand("CARD", BigDecimal.valueOf(800)))), null);

        corrections.approve(ask(sale, SaleCorrectionType.PAYMENT_METHOD, "CASH", null).id(), asRequested());

        // The parts are gone from the sale, but what was charged is still readable in the audit log.
        String changes = jdbc.queryForObject("select changes from audit_log where store_id = ? and entity_id = ?",
                String.class, STORE, sale.id());
        assertTrue(changes.contains("NEQUI 700") && changes.contains("CARD 800") && changes.contains("CASH 500"), changes);
    }

    @Test
    void changingACreditSaleToCashClearsTheDebt() {
        SaleDto sale = sell(ana, "CREDIT");

        corrections.approve(ask(sale, SaleCorrectionType.PAYMENT_METHOD, "CASH", null).id(), asRequested());

        assertMoney(0, debt(ana));
        assertMoney(2000, saleFacade.getById(sale.id()).orElseThrow().cashReceived());
    }

    @Test
    void changingTheCustomerOfACreditSaleMovesTheDebt() {
        SaleDto sale = sell(ana, "CREDIT");

        corrections.approve(ask(sale, SaleCorrectionType.CUSTOMER, null, luis).id(), asRequested());

        assertMoney(0, debt(ana));
        assertMoney(2000, debt(luis));
        assertEquals(luis, saleFacade.getById(sale.id()).orElseThrow().customerId());
    }

    @Test
    void aCreditSaleAlreadyPaidInPartIsNotChanged() {
        SaleDto sale = sell(ana, "CREDIT");
        creditFacade.registerPayment(ana, new com.sciencebot.pos.credit.RegisterPaymentCommand(BigDecimal.valueOf(500), "CASH", null));
        Long id = ask(sale, SaleCorrectionType.VOID, null, null).id();

        assertThrows(IllegalArgumentException.class, () -> corrections.approve(id, asRequested()));
        assertMoney(1500, debt(ana));
        assertEquals(18, stock());
    }

    @Test
    void aSaleOfAClosedCashSessionCannotBeRequestedNorApproved() {
        SaleDto first = sell(ana, "CASH");
        SaleDto second = sell(ana, "CASH");
        Long id = ask(first, SaleCorrectionType.VOID, null, null).id();
        cashRegister.close(sessionId, new CloseCashSessionCommand(BigDecimal.valueOf(4000), null));

        assertThrows(IllegalArgumentException.class, () -> corrections.approve(id, asRequested()));
        assertThrows(IllegalArgumentException.class, () -> ask(second, SaleCorrectionType.VOID, null, null));
        assertEquals(16, stock());
    }

    @Test
    void aRequestIsReviewedOnceAndARejectedOneLeavesTheSaleAlone() {
        SaleDto sale = sell(ana, "CASH");
        Long id = ask(sale, SaleCorrectionType.VOID, null, null).id();
        assertThrows(IllegalArgumentException.class, () -> ask(sale, SaleCorrectionType.VOID, null, null));

        corrections.reject(id, asRequested());

        assertThrows(IllegalArgumentException.class, () -> corrections.reject(id, asRequested()));
        assertEquals(false, saleFacade.getById(sale.id()).orElseThrow().voided());
        assertEquals(18, stock());
    }

    @Test
    void voidingAComboSaleReturnsTheStockOfItsProducts() {
        Long comboId = comboFacade.create(new SaveComboCommand("Trio", BigDecimal.valueOf(2500), null,
                List.of(new SaveComboComponentCommand(productId, null, 3)))).id();
        SaleDto sale = saleFacade.registerSale(new CreateSaleCommand(ana, BigDecimal.valueOf(50000), false,
                List.of(new CreateSaleItemCommand(null, null, 2, null, comboId)), "CASH", null, null), null);
        assertEquals(14, stock());

        corrections.approve(ask(sale, SaleCorrectionType.VOID, null, null).id(), asRequested());

        assertEquals(20, stock());
    }

    @Test
    void aRejectedRequestCanBeReviewedAgainAndApproved() {
        SaleDto sale = sell(ana, "CASH");
        Long id = ask(sale, SaleCorrectionType.VOID, null, null).id();
        corrections.reject(id, asRequested());

        SaleCorrectionDto approved = corrections.approve(id, asRequested());

        assertEquals(SaleCorrectionStatus.APPROVED, approved.status());
        assertThrows(IllegalArgumentException.class, () -> corrections.approve(id, asRequested()));
        assertTrue(saleFacade.getById(sale.id()).orElseThrow().voided());
        assertEquals(20, stock());
    }

    @Test
    void aRejectedRequestWaitsWhileTheSaleHasAnotherPendingOne() {
        SaleDto sale = sell(ana, "CASH");
        Long rejected = ask(sale, SaleCorrectionType.VOID, null, null).id();
        corrections.reject(rejected, asRequested());
        ask(sale, SaleCorrectionType.PAYMENT_METHOD, "NEQUI", null);

        assertThrows(IllegalArgumentException.class, () -> corrections.approve(rejected, asRequested()));
        assertEquals(18, stock());
    }

    private SaleCorrectionDto askLines(SaleDto sale, CreateSaleItemCommand... lines) {
        return corrections.request(sale.id(), new RequestSaleCorrectionCommand(SaleCorrectionType.ITEMS, null, null,
                "no era eso", List.of(lines)));
    }

    private Long otherProduct(int price, int quantity) {
        Long id = productFacade.createProduct(new CreateProductCommand("CR-2", null, "Other",
                categoryFacade.listAll().get(0).id(), null, BigDecimal.valueOf(100), BigDecimal.valueOf(price),
                0, 0, null, null, BigDecimal.ZERO, null)).id();
        inventoryFacade.registerMovement(id, "ENTRY", quantity, "stock");
        return id;
    }

    private int stockOf(Long id) {
        return productFacade.getById(id).orElseThrow().quantityAvailable();
    }

    @Test
    void removingUnitsLowersTheTotalTheCashAndReturnsTheStock() {
        SaleDto sale = sell(ana, "CASH");

        corrections.approve(askLines(sale, new CreateSaleItemCommand(productId, 1)).id(), asRequested());

        SaleDto after = saleFacade.getById(sale.id()).orElseThrow();
        assertMoney(1000, after.totalAmount());
        assertEquals(1, after.items().get(0).quantity());
        assertEquals(19, stock());
        assertMoney(1000, cashRegister.current().orElseThrow().expectedCash());
    }

    @Test
    void anAddedProductTakesTheCatalogPriceAndMovesItsStock() {
        SaleDto sale = sell(ana, "CASH");
        Long other = otherProduct(3000, 5);

        SaleCorrectionDto asked = askLines(sale, new CreateSaleItemCommand(productId, 2),
                new CreateSaleItemCommand(other, 1));
        assertMoney(3000, asked.requestedItems().get(1).unitPrice());
        corrections.approve(asked.id(), asRequested());

        assertMoney(5000, saleFacade.getById(sale.id()).orElseThrow().totalAmount());
        assertEquals(18, stock());
        assertEquals(4, stockOf(other));
    }

    @Test
    void aReplacedProductLeavesTheSaleAndGoesBackToStock() {
        SaleDto sale = sell(ana, "CASH");
        Long other = otherProduct(3000, 5);

        corrections.approve(askLines(sale, new CreateSaleItemCommand(other, 2)).id(), asRequested());

        SaleDto after = saleFacade.getById(sale.id()).orElseThrow();
        assertEquals(1, after.items().size());
        assertEquals(other, after.items().get(0).productId());
        assertMoney(6000, after.totalAmount());
        assertEquals(20, stock());
        assertEquals(3, stockOf(other));
    }

    @Test
    void theDebtOfACreditSaleFollowsTheNewTotal() {
        SaleDto sale = sell(ana, "CREDIT");

        corrections.approve(askLines(sale, new CreateSaleItemCommand(productId, 3)).id(), asRequested());

        assertMoney(3000, debt(ana));
        assertEquals(17, stock());
    }

    @Test
    void theAdministratorMayAdjustTheRequestedLines() {
        SaleDto sale = sell(ana, "CASH");
        Long id = askLines(sale, new CreateSaleItemCommand(productId, 1)).id();

        corrections.approve(id, new ReviewSaleCorrectionCommand(null, null, null,
                List.of(new CreateSaleItemCommand(productId, 4))));

        assertMoney(4000, saleFacade.getById(sale.id()).orElseThrow().totalAmount());
        assertEquals(16, stock());
    }

    @Test
    void aLineChangeWithoutStockChangesNothing() {
        SaleDto sale = sell(ana, "CASH");
        Long id = askLines(sale, new CreateSaleItemCommand(productId, 21)).id();

        assertThrows(IllegalArgumentException.class, () -> corrections.approve(id, asRequested()));
        assertMoney(2000, saleFacade.getById(sale.id()).orElseThrow().totalAmount());
        assertEquals(18, stock());
    }

    @Test
    void theSameLinesOrNoLinesAreNotACorrection() {
        SaleDto sale = sell(ana, "CASH");

        assertThrows(IllegalArgumentException.class, () -> askLines(sale, new CreateSaleItemCommand(productId, 2)));
        assertThrows(IllegalArgumentException.class, () -> askLines(sale));
    }

    @Test
    void theLinesOfASplitSaleAreNotChanged() {
        SaleDto sale = saleFacade.registerSale(new CreateSaleCommand(null, BigDecimal.valueOf(500), false,
                List.of(new CreateSaleItemCommand(productId, 2)), "CASH", null, null, null,
                List.of(new SalePaymentCommand("CASH", BigDecimal.valueOf(500)),
                        new SalePaymentCommand("NEQUI", BigDecimal.valueOf(1500)))), null);

        assertThrows(IllegalArgumentException.class, () -> askLines(sale, new CreateSaleItemCommand(productId, 1)));
    }

    @Test
    void changingComboQuantityMovesTheStockOfItsProducts() {
        Long comboId = comboFacade.create(new SaveComboCommand("Trio", BigDecimal.valueOf(2500), null,
                List.of(new SaveComboComponentCommand(productId, null, 3)))).id();
        SaleDto sale = saleFacade.registerSale(new CreateSaleCommand(ana, BigDecimal.valueOf(50000), false,
                List.of(new CreateSaleItemCommand(null, null, 2, null, comboId)), "CASH", null, null), null);

        corrections.approve(askLines(sale, new CreateSaleItemCommand(null, null, 1, null, comboId)).id(), asRequested());

        assertEquals(17, stock());
        assertMoney(2500, saleFacade.getById(sale.id()).orElseThrow().totalAmount());
    }

    /** The global catalog that Flyway seeds in a real database. */
    private void seedPaymentMethods() {
        if (jdbc.queryForObject("select count(*) from parameter_topics where code = 'PAYMENT_METHODS'", Integer.class) == 0) {
            jdbc.update("insert into parameter_topics (code, name, is_system, created_at, updated_at) "
                    + "values ('PAYMENT_METHODS', 'Payment methods', true, current_timestamp, current_timestamp)");
        }
        for (String code : new String[] {"CASH", "NEQUI", "CARD", "TRANSFER", "CREDIT"}) {
            jdbc.update("insert into parameter_values (topic_id, code, label, sort_order, active, created_at, updated_at) "
                    + "select t.id, ?, ?, 1, true, current_timestamp, current_timestamp from parameter_topics t "
                    + "where t.code = 'PAYMENT_METHODS' and not exists (select 1 from parameter_values v "
                    + "where v.topic_id = t.id and v.code = ?)", code, code, code);
        }
    }

    private void signIn(String username, String role) {
        TenantContext.setStoreId(STORE);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    void aPaymentMethodOutsideTheCatalogIsRefused() {
        SaleDto sale = sell(ana, "CASH");

        assertThrows(IllegalArgumentException.class,
                () -> ask(sale, SaleCorrectionType.PAYMENT_METHOD, "banana", null));
    }

    @Test
    void theSellerKeepsTheCreditAccountAfterAnApprovedChange() {
        userFacade.createUser(new CreateUserCommand("s", "corrseller", "cs@test.local", "Password123", "SELLER", STORE));
        signIn("corrseller", "SELLER");
        cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        Long id = ask(sell(ana, "CREDIT"), SaleCorrectionType.CUSTOMER, null, luis).id();

        signIn("corrections", "ADMINISTRATOR");
        corrections.approve(id, asRequested());

        signIn("corrseller", "SELLER");
        assertTrue(creditFacade.listAccounts(null, true, PageRequest.of(0, 10)).getContent().stream()
                .anyMatch(a -> a.customerId().equals(luis)));
    }

    @Test
    void aVoidedSaleIsNeverInvoicedEvenWithDataLoadedBefore() {
        SaleDto sale = sell(ana, "CASH");
        SaleDto loadedBefore = saleFacade.getById(sale.id()).orElseThrow();
        corrections.approve(ask(sale, SaleCorrectionType.VOID, null, null).id(), asRequested());

        assertThrows(IllegalArgumentException.class, () -> invoices.processElectronicInvoice(loadedBefore));
        assertEquals(0, jdbc.queryForObject("select count(*) from electronic_invoices where sale_id = ?",
                Integer.class, sale.id()));
    }

    @Test
    void approvingAVoidDoesNotDeadlockWithASaleOfTheSameProduct() throws Exception {
        inventoryFacade.registerMovement(productId, "ENTRY", 500, "more");
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var failures = new java.util.ArrayList<String>();
        try {
            for (int i = 0; i < 40; i++) {
                Long id = ask(sell(ana, "CASH"), SaleCorrectionType.VOID, null, null).id();
                var go = new java.util.concurrent.CountDownLatch(1);
                var approval = pool.submit(() -> {
                    go.await();
                    signIn("corrections", "ADMINISTRATOR");
                    return corrections.approve(id, asRequested());
                });
                var sale = pool.submit(() -> {
                    go.await();
                    signIn("corrections", "ADMINISTRATOR");
                    return sell(ana, "CASH");
                });
                go.countDown();
                for (var task : List.of(approval, sale)) {
                    try {
                        task.get();
                    } catch (java.util.concurrent.ExecutionException e) {
                        failures.add(e.getCause().getClass().getSimpleName());
                    }
                }
            }
        } finally {
            pool.shutdown();
        }
        assertEquals(List.of(), failures);
    }

    @Test
    void aCorrectionCannotLeaveAnIncompletePromotionGroup() {
        promotionFacade.setEnabled(true);
        Long pair = promotionFacade.createProductPromotion(new com.sciencebot.pos.promotions.SaveProductPromotionCommand(
                "Par", productId, null, BigDecimal.valueOf(1500), java.time.LocalDate.now(), 3, 2)).id();
        SaleDto sale = saleFacade.registerSale(new CreateSaleCommand(null, BigDecimal.valueOf(50000), false,
                List.of(new CreateSaleItemCommand(productId, null, 2, null, null, pair)), "CASH", null, null), null);

        assertThrows(IllegalArgumentException.class, () -> corrections.request(sale.id(),
                new RequestSaleCorrectionCommand(SaleCorrectionType.ITEMS, null, null, "solo llevó uno",
                        List.of(new CreateSaleItemCommand(productId, null, 1, null, null, pair)))));
    }
}
