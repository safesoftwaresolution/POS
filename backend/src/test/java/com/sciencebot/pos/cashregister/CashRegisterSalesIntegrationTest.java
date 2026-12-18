package com.sciencebot.pos.cashregister;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.credit.CreditFacade;
import com.sciencebot.pos.credit.RegisterPaymentCommand;
import com.sciencebot.pos.customers.CreateCustomerCommand;
import com.sciencebot.pos.customers.CustomerFacade;
import com.sciencebot.pos.finance.FinanceFacade;
import com.sciencebot.pos.finance.MovementDto;
import com.sciencebot.pos.finance.MovementType;
import org.springframework.data.domain.Pageable;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.sales.*;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/** Sales, cash credit payments and returns against cash sessions, with real beans on H2. */
@SpringBootTest
class CashRegisterSalesIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9700);
    private static final BigDecimal PRICE = new BigDecimal("3000");

    @Autowired private CashRegisterFacade cashRegister;
    @Autowired private SaleFacade saleFacade;
    @Autowired private CreditFacade creditFacade;
    @Autowired private CustomerFacade customerFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private FinanceFacade financeFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private String ana;
    private String admin;
    private Long productId;

    @BeforeEach
    void setUp() {
        // The test profile builds the schema with Hibernate, which does not know the invoice sequence of V1.
        jdbc.execute("create sequence if not exists invoice_seq start with 80000");
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        ana = createUser("ana", "SELLER");
        admin = createUser("admin", "ADMINISTRATOR");
        loginAs(admin, "ADMINISTRATOR");
        Long categoryId = categoryFacade.listAll().stream()
                .filter(c -> c.name().equals("Alimentos y Abarrotes")).findFirst().orElseThrow().id();
        productId = productFacade.createProduct(new CreateProductCommand("CJ-1", null, "Arroz caja", categoryId, null,
                BigDecimal.valueOf(2000), PRICE, 5, 0, null, null, BigDecimal.ZERO, null)).id();
        inventoryFacade.registerMovement(productId, "ENTRY", 1000, "stock inicial");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from sale_return_items where sale_return_id in (select id from sale_returns where store_id = ?)", storeId);
        jdbc.update("delete from sale_returns where store_id = ?", storeId);
        jdbc.update("delete from credit_movements where store_id = ?", storeId);
        jdbc.update("delete from credit_accounts where store_id = ?", storeId);
        jdbc.update("delete from sale_payments where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from sales where store_id = ?", storeId);
        jdbc.update("delete from finance_movements where store_id = ?", storeId);
        jdbc.update("delete from cash_movements where store_id = ?", storeId);
        jdbc.update("delete from cash_session_totals where session_id in (select id from cash_sessions where store_id = ?)", storeId);
        jdbc.update("delete from cash_sessions where store_id = ?", storeId);
        jdbc.update("delete from cash_register_settings where store_id = ?", storeId);
        jdbc.update("delete from settings where id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
        jdbc.update("delete from inventory_movements where store_id = ?", storeId);
        jdbc.update("delete from customers where store_id = ?", storeId);
        jdbc.update("delete from products where store_id = ?", storeId);
        jdbc.update("delete from users where store_id = ?", storeId);
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private String createUser(String prefix, String role) {
        String username = prefix + "-" + storeId;
        userFacade.createUser(new CreateUserCommand(prefix + " tester", username, username + "@test.local",
                "Password123", role, storeId));
        return username;
    }

    private static void loginAs(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private void requireSessions() {
        jdbc.update("insert into cash_register_settings(store_id, required, updated_at) values (?, true, current_timestamp)", storeId);
    }

    private SaleDto sell(int quantity, String method) {
        BigDecimal total = PRICE.multiply(BigDecimal.valueOf(quantity));
        return saleFacade.registerSale(new CreateSaleCommand(null, total, false,
                List.of(new CreateSaleItemCommand(productId, quantity)), method));
    }

    private Long sessionOf(Long saleId) {
        return jdbc.query("select cash_session_id from sales where id = ?", rs -> rs.next() ? (Long) rs.getObject(1) : null, saleId);
    }

    private static boolean same(String expected, BigDecimal actual) {
        return new BigDecimal(expected).compareTo(actual) == 0;
    }

    @Autowired private com.sciencebot.pos.settings.SettingsFacade settingsFacade;
    @Autowired private com.sciencebot.pos.reports.internal.repositories.ReportDao reportDao;
    @Autowired private com.sciencebot.pos.finance.internal.repositories.FinanceReadDao financeDao;

    private CreateSaleCommand ticket(int quantity, String cashReceived, String discount, SalePaymentCommand... payments) {
        return new CreateSaleCommand(null, new BigDecimal(cashReceived), false,
                List.of(new CreateSaleItemCommand(productId, quantity)), "CASH", null, null,
                discount == null ? null : new BigDecimal(discount), List.of(payments));
    }

    private static SalePaymentCommand part(String method, String amount) {
        return new SalePaymentCommand(method, new BigDecimal(amount));
    }

    @Test
    void aSellerCanOnlyDiscountWhatTheStoreAllows() {
        loginAs(ana, "SELLER");
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(ticket(2, "6000", "100")));

        loginAs(admin, "ADMINISTRATOR");
        settingsFacade.updatePosSettings(new com.sciencebot.pos.settings.PosSettingsDto(true, new BigDecimal("10")));
        loginAs(ana, "SELLER");
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(ticket(2, "6000", "601")));

        SaleDto sale = saleFacade.registerSale(ticket(2, "6000", "600"));

        assertTrue(same("5400", sale.totalAmount()));
        assertTrue(same("600", sale.discountAmount()));
        assertTrue(same("600", sale.cashChange()));
        assertTrue(same("5400", sale.items().get(0).subtotal()));
    }

    @Test
    void returningADiscountedLineUnitByUnitGivesBackExactlyWhatWasCharged() {
        cashRegister.open(new OpenCashSessionCommand(new BigDecimal("10000")));
        SaleDto sale = saleFacade.registerSale(ticket(3, "9000", "1000"));
        Long itemId = sale.items().get(0).id();

        BigDecimal back = BigDecimal.ZERO;
        for (int i = 0; i < 3; i++) {
            back = back.add(saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("prueba",
                    List.of(new CreateSaleReturnItemCommand(itemId, 1)))).totalRefund());
        }

        assertTrue(same("8000", back));
        assertTrue(same("10000", cashRegister.current().orElseThrow().expectedCash()));
    }

    @Test
    void aSplitSaleReachesTheDrawerTheReportsAndTheRefundsByMethod() {
        loginAs(ana, "SELLER");
        cashRegister.open(new OpenCashSessionCommand(new BigDecimal("10000")));
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(
                ticket(2, "2000", null, part("CASH", "2000"), part("NEQUI", "3000"))));
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(
                ticket(2, "2000", null, part("CASH", "2000"), part("CREDIT", "4000"))));

        SaleDto sale = saleFacade.registerSale(ticket(2, "5000", null, part("CASH", "2000"), part("NEQUI", "4000")));

        assertEquals("MIXED", sale.paymentMethod());
        assertEquals("NEQUI", sale.mainPaymentMethod());
        assertTrue(same("3000", sale.cashChange()));
        CashSessionDto live = cashRegister.current().orElseThrow();
        assertTrue(same("12000", live.expectedCash()));
        assertEquals(1, live.salesCount());
        assertTrue(same("4000", live.totalByPaymentMethod().get("NEQUI")));

        // Devolver una unidad (3000): primero los 2000 en efectivo y el resto por Nequi.
        SaleReturnDto returned = saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("prueba",
                List.of(new CreateSaleReturnItemCommand(sale.items().get(0).id(), 1))));
        assertTrue(same("3000", returned.totalRefund()));
        assertTrue(same("10000", cashRegister.current().orElseThrow().expectedCash()));

        var from = java.time.LocalDate.now().atStartOfDay();
        var to = from.plusDays(1);
        var sold = reportDao.findSalesTotalsByPaymentMethod(storeId, from, to);
        assertEquals(2, sold.size());
        var income = financeDao.findIncomeByPaymentMethod(storeId, from, to).stream().collect(
                java.util.stream.Collectors.toMap(i -> i.paymentMethod(), i -> i.total()));
        assertTrue(same("0", income.get("CASH")));
        assertTrue(same("3000", income.get("NEQUI")));
    }

    @Test
    void aSaleCanBePaidWithSeveralMethodsAndEachPartRecordsWhoTookItAndWhen() {
        loginAs(ana, "SELLER");
        // 2 x 3000 = 6000: the same method twice, parts that do not add up and a single part are all refused.
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(
                ticket(2, "1000", null, part("CASH", "1000"), part("NEQUI", "2000"), part("CASH", "3000"))));
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(
                ticket(2, "1000", null, part("CASH", "1000"), part("NEQUI", "2000"), part("CARD", "2000"))));
        assertThrows(IllegalArgumentException.class, () -> saleFacade.registerSale(
                ticket(2, "6000", null, part("CASH", "6000"))));

        SaleDto sale = saleFacade.registerSale(
                ticket(2, "1000", null, part("CASH", "1000"), part("NEQUI", "2000"), part("CARD", "3000")));

        assertEquals("MIXED", sale.paymentMethod());
        assertEquals(3, sale.payments().size());
        assertTrue(same("0", sale.cashChange()));
        for (SalePaymentDto payment : sale.payments()) {
            assertEquals(ana, payment.recordedBy());
            assertNotNull(payment.createdAt());
        }
        assertEquals(3, jdbc.queryForObject("select count(*) from sale_payments where sale_id = ? and created_by is not null "
                + "and created_at is not null", Integer.class, sale.id()));
    }

    @Test
    void cashPutInAndTakenOutOfTheDrawerMovesTheExpectedCash() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("10000")));
        sell(2, "CASH");

        cashRegister.addMovement(new CashMovementCommand(CashMovementType.OUT, new BigDecimal("4000"), "Domicilio"));
        CashSessionDto live = cashRegister.addMovement(
                new CashMovementCommand(CashMovementType.IN, new BigDecimal("1000"), " Sencillo "));

        assertTrue(same("13000", live.expectedCash()));
        assertTrue(same("1000", live.cashIn()));
        assertTrue(same("4000", live.cashOut()));
        assertEquals(List.of("Sencillo", "Domicilio"),
                cashRegister.movements(open.id()).stream().map(CashMovementDto::reason).toList());
        CashSessionDto closed = cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("13000"), null));
        assertTrue(same("0", closed.difference()));
        assertTrue(same("4000", closed.cashOut()));
    }

    @Test
    void aWithdrawalFromTheDrawerBecomesOneLinkedExpenseInFinanceAndAMoneyPutInDoesNot() {
        loginAs(ana, "SELLER");
        cashRegister.open(new OpenCashSessionCommand(new BigDecimal("10000")));

        cashRegister.addMovement(new CashMovementCommand(CashMovementType.OUT, new BigDecimal("4000"), "Domicilio", "Transporte"));
        cashRegister.addMovement(new CashMovementCommand(CashMovementType.OUT, new BigDecimal("1500"), "Hielo"));
        cashRegister.addMovement(new CashMovementCommand(CashMovementType.IN, new BigDecimal("1000"), "Sencillo"));

        loginAs(admin, "ADMINISTRATOR");
        List<MovementDto> expenses = financeFacade.listMovements(null, null, Pageable.unpaged()).getContent();
        assertEquals(2, expenses.size());
        assertTrue(expenses.stream().allMatch(m -> m.type() == MovementType.EXPENSE && "CASH".equals(m.paymentMethod())
                && m.cashMovementId() != null && ana.equals(m.username())));
        MovementDto hielo = expenses.stream().filter(m -> "Hielo".equals(m.description())).findFirst().orElseThrow();
        MovementDto domicilio = expenses.stream().filter(m -> "Domicilio".equals(m.description())).findFirst().orElseThrow();
        assertEquals("Salida de caja", hielo.category());
        assertEquals("Transporte", domicilio.category());
        assertTrue(same("4000", domicilio.amount()));
        assertEquals(1, jdbc.queryForObject("select count(*) from finance_movements where cash_movement_id = "
                + "(select id from cash_movements where reason = 'Domicilio' and store_id = ?)", Integer.class, storeId));
        var edit = new com.sciencebot.pos.finance.SaveMovementCommand(MovementType.EXPENSE, "Otros", null,
                BigDecimal.TEN, "CASH", null);
        assertThrows(IllegalArgumentException.class, () -> financeFacade.updateMovement(domicilio.id(), edit));
        assertThrows(IllegalArgumentException.class, () -> financeFacade.deleteMovement(domicilio.id()));
    }

    @Test
    void theClosingReportBreaksDownTheBaseTheCashTheTransfersAndTheExpenses() {
        loginAs(admin, "ADMINISTRATOR");
        Long maria = customerFacade.createCustomer(new CreateCustomerCommand("Maria Lopez", "2002-" + storeId, null, null, null)).id();
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("100000")));
        sell(2, "CASH");                                                                  // 6000 cash
        sell(1, "NEQUI");                                                                 // 3000
        sell(2, "NEQUI");                                                                 // 6000
        sell(1, "TRANSFER");                                                              // 3000
        saleFacade.registerSale(ticket(2, "2000", null, part("CASH", "2000"), part("NEQUI", "4000")));
        saleFacade.registerSale(new CreateSaleCommand(maria, BigDecimal.ZERO, false,
                List.of(new CreateSaleItemCommand(productId, 1)), "CREDIT"));            // 3000 on credit
        creditFacade.registerPayment(maria, new RegisterPaymentCommand(new BigDecimal("1000"), "CASH", null));
        cashRegister.addMovement(new CashMovementCommand(CashMovementType.OUT, new BigDecimal("10000"), "Hielo"));
        cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("98000"), "Faltan mil"));

        CashClosingReportDto report = cashRegister.closingReport(open.id());

        assertEquals(open.id(), report.sessionId());
        assertEquals(ana, report.username());
        assertEquals(ana, report.closedByUsername());
        assertEquals(CashSessionStatus.CLOSED, report.status());
        assertNotNull(report.closedAt());
        assertTrue(same("100000", report.openingFloat()));
        assertTrue(same("8000", report.cashSales()));
        assertTrue(same("1000", report.cashCreditPayments()));
        assertTrue(same("0", report.cashRefunds()));
        assertTrue(same("0", report.cashIn()));
        assertTrue(same("10000", report.cashOut()));
        assertTrue(same("99000", report.expectedCash()));
        assertTrue(same("98000", report.countedCash()));
        assertTrue(same("-1000", report.difference()));
        assertEquals("Faltan mil", report.note());
        assertEquals(6, report.salesCount());
        assertTrue(same("3000", report.creditSales()));
        var byMethod = report.nonCashPayments().stream().collect(
                java.util.stream.Collectors.toMap(CashClosingReportDto.PaymentMethodLine::method, l -> l));
        assertEquals(java.util.Set.of("NEQUI", "TRANSFER"), byMethod.keySet());
        assertEquals(3, byMethod.get("NEQUI").count());
        assertTrue(same("13000", byMethod.get("NEQUI").amount()));
        assertEquals(1, byMethod.get("TRANSFER").count());
        assertTrue(same("3000", byMethod.get("TRANSFER").amount()));
        assertEquals(List.of("Hielo"), report.movements().stream().map(CashMovementDto::reason).toList());
        assertEquals(CashMovementType.OUT, report.movements().get(0).type());
    }

    @Test
    void anotherSellerCannotReadTheClosingReportOfADrawer() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        String other = createUser("beto", "SELLER");
        loginAs(other, "SELLER");

        assertThrows(EntityNotFoundException.class, () -> cashRegister.closingReport(open.id()));
    }

    @Test
    void aMovementNeedsAnOpenDrawerAReasonAndMoneyThatIsThere() {
        loginAs(ana, "SELLER");
        var out = new CashMovementCommand(CashMovementType.OUT, new BigDecimal("5000"), "Domicilio");
        assertThrows(CashSessionRequiredException.class, () -> cashRegister.addMovement(out));

        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("2000")));
        assertThrows(IllegalArgumentException.class, () -> cashRegister.addMovement(out));
        assertThrows(IllegalArgumentException.class, () -> cashRegister.addMovement(
                new CashMovementCommand(CashMovementType.IN, new BigDecimal("5000"), "  ")));
        assertThrows(IllegalArgumentException.class, () -> cashRegister.addMovement(
                new CashMovementCommand(CashMovementType.IN, BigDecimal.ZERO, "Nada")));
        assertTrue(cashRegister.movements(open.id()).isEmpty());
    }

    @Test
    void anotherSellerCannotReadTheMovementsOfADrawer() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        String other = createUser("beto", "SELLER");
        loginAs(other, "SELLER");

        assertThrows(EntityNotFoundException.class, () -> cashRegister.movements(open.id()));
    }

    @Test
    void aCashSaleIsLinkedToTheSellersSessionAndOnlyCashCountsAsExpectedCash() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("10000")));

        SaleDto cash = sell(2, "CASH");
        SaleDto card = sell(1, "CARD");

        assertEquals(open.id(), sessionOf(cash.id()));
        assertEquals(open.id(), sessionOf(card.id()));
        CashSessionDto live = cashRegister.current().orElseThrow();
        assertTrue(same("16000", live.expectedCash()));
        assertTrue(same("6000", live.totalByPaymentMethod().get("CASH")));
        assertTrue(same("3000", live.totalByPaymentMethod().get("CARD")));
        assertEquals(2, live.salesCount());
    }

    @Test
    void aCashCreditPaymentEntersTheCashiersSessionButATransferDoesNot() {
        loginAs(admin, "ADMINISTRATOR");
        Long maria = customerFacade.createCustomer(new CreateCustomerCommand("Maria Lopez", "1001-" + storeId, null, null, null)).id();
        saleFacade.registerSale(new CreateSaleCommand(maria, BigDecimal.ZERO, false,
                List.of(new CreateSaleItemCommand(productId, 3)), "CREDIT"));
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("1000")));

        creditFacade.registerPayment(maria, new RegisterPaymentCommand(new BigDecimal("2000"), "CASH", null));
        creditFacade.registerPayment(maria, new RegisterPaymentCommand(new BigDecimal("1500"), "TRANSFER", null));

        assertTrue(same("3000", cashRegister.current().orElseThrow().expectedCash()));
        assertEquals(1, jdbc.queryForObject("select count(*) from credit_movements where cash_session_id = ?", Integer.class, open.id()));
    }

    @Test
    void aCashReturnLeavesTheDrawerOfTheUserWhoProcessesItNotTheOneOfTheSale() {
        loginAs(ana, "SELLER");
        CashSessionDto anas = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("1000")));
        SaleDto sale = sell(2, "CASH");
        CashSessionDto anasClosed = cashRegister.close(anas.id(), new CloseCashSessionCommand(new BigDecimal("7000"), null));

        loginAs(admin, "ADMINISTRATOR");
        CashSessionDto admins = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("500")));
        saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("Se equivocó",
                List.of(new CreateSaleReturnItemCommand(sale.items().get(0).id(), 1))));

        assertTrue(same("-2500", cashRegister.getById(admins.id()).expectedCash()),
                "the 3.000 refund leaves the administrator's drawer (500 - 3000)");
        assertTrue(same("7000", cashRegister.getById(anas.id()).expectedCash()), "a closed session never changes");
        assertEquals(anasClosed.closedAt(), cashRegister.getById(anas.id()).closedAt());
    }

    @Test
    void whenTheStoreRequiresItASaleWithoutSessionIsRejectedAndTheStockIsUntouched() {
        requireSessions();
        loginAs(ana, "SELLER");

        assertThrows(CashSessionRequiredException.class, () -> sell(2, "CASH"));

        assertEquals(1000, productFacade.getById(productId).orElseThrow().quantityAvailable());
        assertEquals(0, jdbc.queryForObject("select count(*) from sales where store_id = ?", Integer.class, storeId));
    }

    @Test
    void withoutTheRequirementSalesWorkExactlyAsBeforeAndStayUnlinked() {
        loginAs(ana, "SELLER");

        SaleDto sale = sell(1, "CASH");

        assertNull(sessionOf(sale.id()));
        assertEquals(999, productFacade.getById(productId).orElseThrow().quantityAvailable());
    }

    @Test
    void aSaleAfterTheSessionWasClosedIsRejectedWhenTheStoreRequiresSessions() {
        requireSessions();
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        sell(1, "CASH");
        cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("3000"), null));

        assertThrows(CashSessionRequiredException.class, () -> sell(1, "CASH"));
    }

    /** Several cashiers, each with their own drawer, selling the same product and closing while the others still sell. */
    @Test
    void severalCashiersSellingAtOnceKeepSeparateDrawersAndExactStock() throws Exception {
        requireSessions();
        int cashiers = 6;
        int salesEach = 15;
        List<String> users = java.util.stream.IntStream.range(0, cashiers)
                .mapToObj(i -> createUser("caja" + i, "SELLER")).toList();
        ExecutorService pool = Executors.newFixedThreadPool(cashiers);
        var start = new java.util.concurrent.CountDownLatch(1);

        List<Future<CashSessionDto>> results = users.stream().map(user -> pool.submit(() -> {
            TenantContext.setStoreId(storeId);
            loginAs(user, "SELLER");
            try {
                start.await();
                CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("1000")));
                for (int i = 0; i < salesEach; i++) {
                    sell(1, "CASH");
                }
                BigDecimal expected = new BigDecimal("1000").add(PRICE.multiply(BigDecimal.valueOf(salesEach)));
                return cashRegister.close(open.id(), new CloseCashSessionCommand(expected, null));
            } finally {
                SecurityContextHolder.clearContext();
                TenantContext.clear();
            }
        })).toList();
        start.countDown();

        for (Future<CashSessionDto> result : results) {
            CashSessionDto closed = result.get(60, TimeUnit.SECONDS);
            assertEquals(salesEach, closed.salesCount());
            assertTrue(same("46000", closed.expectedCash()));
            assertTrue(same("0", closed.difference()));
        }
        pool.shutdown();
        assertEquals(1000 - cashiers * salesEach,
                jdbc.queryForObject("select quantity_available from products where id = ?", Integer.class, productId));
        assertEquals(cashiers * salesEach, jdbc.queryForObject(
                "select count(distinct invoice_number) from sales where store_id = ?", Integer.class, storeId));
    }

    @Test
    void closingWhileSalesKeepComingNeverLosesASaleFromTheFrozenCash() throws Exception {
        requireSessions();
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(new OpenCashSessionCommand(new BigDecimal("1000")));
        AtomicInteger sold = new AtomicInteger();
        AtomicBoolean stop = new AtomicBoolean();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<?> seller = pool.submit(() -> {
            TenantContext.setStoreId(storeId);
            loginAs(ana, "SELLER");
            try {
                while (!stop.get()) {
                    sell(1, "CASH");
                    sold.incrementAndGet();
                }
            } catch (CashSessionRequiredException | CashSessionClosedException expected) {
                // the close won: no more sales can enter this session
            } finally {
                SecurityContextHolder.clearContext();
                TenantContext.clear();
            }
        });

        long deadline = System.currentTimeMillis() + 15_000;
        while (sold.get() < 5 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        CashSessionDto closed = cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("1000"), "arqueo con ventas en curso"));
        stop.set(true);
        seller.get(30, TimeUnit.SECONDS);
        pool.shutdown();

        BigDecimal linked = jdbc.queryForObject(
                "select coalesce(sum(total_amount), 0) from sales where cash_session_id = ? and payment_method = 'CASH'",
                BigDecimal.class, open.id());
        assertTrue(sold.get() >= 5, "some sales must have happened before the close");
        assertEquals(0, new BigDecimal("1000").add(linked).compareTo(closed.expectedCash()),
                "every sale committed into the session is inside the frozen expected cash");
        assertEquals(0, new BigDecimal("1000").add(linked).compareTo(cashRegister.getById(open.id()).expectedCash()));
    }
}
