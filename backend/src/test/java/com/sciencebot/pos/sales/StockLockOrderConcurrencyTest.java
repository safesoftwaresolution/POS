package com.sciencebot.pos.sales;

import com.sciencebot.pos.cashregister.CashRegisterFacade;
import com.sciencebot.pos.cashregister.OpenCashSessionCommand;
import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.credit.CreditFacade;
import com.sciencebot.pos.credit.RegisterPaymentCommand;
import com.sciencebot.pos.customers.CreateCustomerCommand;
import com.sciencebot.pos.customers.CustomerFacade;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.purchases.CreatePurchaseCommand;
import com.sciencebot.pos.purchases.CreatePurchaseItemCommand;
import com.sciencebot.pos.purchases.PurchaseFacade;
import com.sciencebot.pos.suppliers.CreateSupplierCommand;
import com.sciencebot.pos.suppliers.SupplierFacade;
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
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Transactions that lock the same rows (products and their lots, a customer's debt, the cash drawer) at the same time.
 * Without a single lock order each of them holds one and waits for the other, and the database cancels one.
 */
// H2 gives up on a row after 2 s; eight transactions queued on one row can outlast that on a slow machine.
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:lockorder;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;LOCK_TIMEOUT=20000")
class StockLockOrderConcurrencyTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9970);
    private static final int ROUNDS = 30;
    private static final int THREADS = 8;
    private static final int STOCK = 100_000;

    @Autowired private SaleFacade saleFacade;
    @Autowired private SaleCorrectionFacade corrections;
    @Autowired private PurchaseFacade purchaseFacade;
    @Autowired private SupplierFacade supplierFacade;
    @Autowired private CashRegisterFacade cashRegister;
    @Autowired private CustomerFacade customerFacade;
    @Autowired private CreditFacade creditFacade;
    @Autowired private ProductFacade productFacade;
    @Autowired private InventoryFacade inventoryFacade;
    @Autowired private CategoryFacade categoryFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcTemplate jdbc;

    private Long storeId;
    private String admin;
    private Long first;
    private Long second;

    @BeforeEach
    void setUp() {
        jdbc.execute("create sequence if not exists invoice_seq start with 70000");
        storeId = STORE_IDS.incrementAndGet();
        admin = "locks-" + storeId;
        signIn();
        userFacade.createUser(new CreateUserCommand("locks", admin, admin + "@test.local", "Password123", "ADMINISTRATOR", storeId));
        first = product("A");
        second = product("B");
    }

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        jdbc.update("delete from sale_correction_requests where store_id = ?", storeId);
        jdbc.update("delete from sale_return_items where sale_return_id in (select id from sale_returns where store_id = ?)", storeId);
        jdbc.update("delete from sale_returns where store_id = ?", storeId);
        jdbc.update("delete from sale_items where sale_id in (select id from sales where store_id = ?)", storeId);
        jdbc.update("delete from purchase_items where purchase_id in (select id from purchases where store_id = ?)", storeId);
        jdbc.update("delete from cash_session_totals where session_id in (select id from cash_sessions where store_id = ?)", storeId);
        jdbc.update("delete from product_lots where product_id in (select id from products where store_id = ?)", storeId);
        for (String table : new String[] {"purchases", "suppliers", "sales", "cash_sessions", "credit_movements",
                "credit_accounts", "audit_log", "inventory_movements", "customers", "products", "users"}) {
            jdbc.update("delete from " + table + " where store_id = ?", storeId);
        }
    }

    @Test
    void salesListingTheSameProductsInOppositeOrder_allGoThrough() throws Exception {
        inParallel(i -> sell(i % 2 == 0 ? first : second, i % 2 == 0 ? second : first));

        signIn();
        assertEquals(STOCK - ROUNDS * THREADS, stock(first));
        assertEquals(STOCK - ROUNDS * THREADS, stock(second));
    }

    @Test
    void purchasesAndSalesInOppositeOrder_allGoThrough() throws Exception {
        Long supplierId = supplierFacade.createSupplier(new CreateSupplierCommand(
                "Proveedor " + storeId, "NIT-" + storeId, "x", "p" + storeId + "@test.local", "3000000000", "x")).id();

        inParallel(i -> {
            if (i % 2 == 0) {
                sell(first, second);
            } else {
                purchaseFacade.registerPurchase(new CreatePurchaseCommand(supplierId, null, List.of(
                        line(second), line(first))));
            }
        });

        signIn();
        assertEquals(STOCK, stock(first));
        assertEquals(STOCK, stock(second));
    }

    @Test
    void returnsAndSalesInOppositeOrder_allGoThrough() throws Exception {
        List<SaleDto> sold = new ArrayList<>();
        for (int i = 0; i < ROUNDS * THREADS / 2; i++) {
            sold.add(sell(first, second));
        }

        inParallel(i -> {
            if (i % 2 == 0) {
                sell(first, second);
            } else {
                SaleDto sale = sold.get(i / 2);
                saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("back", List.of(
                        new CreateSaleReturnItemCommand(sale.items().get(1).id(), 1),
                        new CreateSaleReturnItemCommand(sale.items().get(0).id(), 1))));
            }
        });

        signIn();
        assertEquals(STOCK - ROUNDS * THREADS / 2, stock(first));
        assertEquals(STOCK - ROUNDS * THREADS / 2, stock(second));
    }

    @Test
    void voidingCreditSalesWhileTheSameCustomerBuysAgain_allGoThrough() throws Exception {
        Long customerId = customerFacade.getOrCreateCustomer(
                new CreateCustomerCommand("Ana", "1001", null, null, null)).id();
        creditFacade.setCreditLimit(customerId, BigDecimal.valueOf(100_000_000));
        cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        List<Long> requests = new ArrayList<>();
        for (int i = 0; i < ROUNDS * THREADS / 2; i++) {
            SaleDto sale = sellOnCredit(customerId);
            requests.add(corrections.request(sale.id(),
                    new RequestSaleCorrectionCommand(SaleCorrectionType.VOID, null, null, "mistake")).id());
        }

        inParallel(i -> {
            if (i % 2 == 0) {
                sellOnCredit(customerId);
            } else {
                corrections.approve(requests.get(i / 2), new ReviewSaleCorrectionCommand(null, null, null));
            }
        });

        signIn();
        assertEquals(STOCK - ROUNDS * THREADS / 2, stock(first));
    }

    /**
     * A lot row is a second lock. Each sale leaves units to take out of the lot, so the entry and the return that race
     * next both rewrite it: they have to take the product before its lots.
     */
    @Test
    void aReturnAndAManualEntryOfAProductWithLots_bothGoThrough() throws Exception {
        // All of its stock is in the lot: with loose stock on top, a sale would not touch the lot at all.
        Long lotted = emptyProduct("LOT");
        inventoryFacade.registerMovement(lotted, "ENTRY", STOCK, "lot", java.time.LocalDate.now().plusYears(1), "L-1");
        int rounds = 100;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<String> failures = new ArrayList<>();
        try {
            for (int round = 0; round < rounds; round++) {
                signIn();
                // One line only: a second product would delay the return's lock and let the entry finish first.
                SaleDto sale = saleFacade.registerSale(new CreateSaleCommand(null, BigDecimal.valueOf(5000), false,
                        List.of(new CreateSaleItemCommand(lotted, 5)), "CASH"));
                CyclicBarrier together = new CyclicBarrier(2);
                List<Future<?>> running = new ArrayList<>();
                running.add(pool.submit(() -> {
                    signIn();
                    together.await();
                    return inventoryFacade.registerMovement(lotted, "ENTRY", 1, "manual entry");
                }));
                running.add(pool.submit(() -> {
                    signIn();
                    together.await();
                    return saleFacade.registerReturn(sale.id(), new CreateSaleReturnCommand("back", List.of(
                            new CreateSaleReturnItemCommand(sale.items().get(0).id(), 1))));
                }));
                for (Future<?> future : running) {
                    try {
                        future.get(60, TimeUnit.SECONDS);
                    } catch (java.util.concurrent.ExecutionException e) {
                        failures.add(e.getCause().toString());
                    }
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(0, failures.size(), () -> failures.size() + " jobs failed, first: " + failures.get(0));
        signIn();
        assertEquals(STOCK - 3 * rounds, stock(lotted));
    }

    /** A cash payment takes the customer's debt and then the drawer; a sale on credit has to follow the same order. */
    @Test
    void cashPaymentsWhileTheSameCustomerBuysOnCredit_allGoThrough() throws Exception {
        Long customerId = creditCustomer("2001");
        cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        for (int i = 0; i < 20; i++) {
            sellOnCredit(customerId);
        }

        inParallel(i -> {
            if (i % 2 == 0) {
                sellOnCredit(customerId);
            } else {
                creditFacade.registerPayment(customerId, new RegisterPaymentCommand(BigDecimal.valueOf(100), "CASH", null));
            }
        });

        signIn();
        assertDebt((20 + ROUNDS * THREADS / 2) * 1000 - ROUNDS * THREADS / 2 * 100, customerId);
    }

    /** The corrected sales are of another product, so only the debt and the drawer are shared. */
    @Test
    void correctingCreditSalesWhileTheSameCustomerBuysOnCredit_allGoThrough() throws Exception {
        Long customerId = creditCustomer("2002");
        cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        List<Long> requests = new ArrayList<>();
        for (int i = 0; i < ROUNDS * THREADS / 2; i++) {
            requests.add(requestCorrection(sellOnCredit(customerId, second), SaleCorrectionType.VOID, null, null));
        }

        inParallel(i -> {
            if (i % 2 == 0) {
                sellOnCredit(customerId);
            } else {
                approve(requests.get(i / 2));
            }
        });

        signIn();
        assertDebt(ROUNDS * THREADS / 2 * 1000, customerId);
    }

    /** Half of the corrections move a sale from one customer to the other and half the other way round. */
    @Test
    void swappingTheCustomerOfCreditSalesBothWays_allGoThrough() throws Exception {
        Long ana = creditCustomer("2003");
        Long luis = creditCustomer("2004");
        cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        List<Long> requests = new ArrayList<>();
        for (int i = 0; i < ROUNDS * THREADS; i++) {
            SaleDto sale = sellOnCredit(i % 2 == 0 ? ana : luis);
            requests.add(requestCorrection(sale, SaleCorrectionType.CUSTOMER, null, i % 2 == 0 ? luis : ana));
        }

        inParallel(i -> approve(requests.get(i)));

        signIn();
        assertDebt(ROUNDS * THREADS / 2 * 1000, ana);
        assertDebt(ROUNDS * THREADS / 2 * 1000, luis);
    }

    /** The account is created by the first charge: two first sales of one customer must not both create it. */
    @Test
    void theFirstTwoCreditSalesOfACustomerAtOnce_bothGoThrough() throws Exception {
        cashRegister.open(new OpenCashSessionCommand(BigDecimal.ZERO));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<String> failures = new ArrayList<>();
        try {
            for (int round = 0; round < 50; round++) {
                signIn();
                // No credit limit set on purpose: that would create the account beforehand.
                Long customerId = customerFacade.getOrCreateCustomer(
                        new CreateCustomerCommand("New " + round, "30" + round, null, null, null)).id();
                CyclicBarrier together = new CyclicBarrier(2);
                List<Future<?>> running = new ArrayList<>();
                for (Long productId : List.of(first, second)) {
                    running.add(pool.submit(() -> {
                        signIn();
                        together.await();
                        return sellOnCredit(customerId, productId);
                    }));
                }
                for (Future<?> future : running) {
                    try {
                        future.get(60, TimeUnit.SECONDS);
                    } catch (java.util.concurrent.ExecutionException e) {
                        failures.add(e.getCause().toString());
                    }
                }
                if (failures.isEmpty()) {
                    signIn();
                    assertDebt(2000, customerId);
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(0, failures.size(), () -> failures.size() + " jobs failed, first: " + failures.get(0));
    }

    private Long creditCustomer(String identification) {
        Long id = customerFacade.getOrCreateCustomer(
                new CreateCustomerCommand("Customer " + identification, identification, null, null, null)).id();
        creditFacade.setCreditLimit(id, BigDecimal.valueOf(100_000_000));
        return id;
    }

    private Long requestCorrection(SaleDto sale, SaleCorrectionType type, String method, Long customerId) {
        return corrections.request(sale.id(), new RequestSaleCorrectionCommand(type, method, customerId, "mistake")).id();
    }

    private void approve(Long requestId) {
        corrections.approve(requestId, new ReviewSaleCorrectionCommand(null, null, null));
    }

    private void assertDebt(int expected, Long customerId) {
        BigDecimal balance = creditFacade.getAccount(customerId).balance();
        assertEquals(0, BigDecimal.valueOf(expected).compareTo(balance), () -> "debt was " + balance);
    }

    private interface Job {
        void run(int index) throws Exception;
    }

    /** Releases {@link #THREADS} jobs at once, {@link #ROUNDS} times; any failed job fails the test. */
    private void inParallel(Job job) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<String> failures = new ArrayList<>();
        try {
            for (int round = 0; round < ROUNDS; round++) {
                CyclicBarrier together = new CyclicBarrier(THREADS);
                List<Future<?>> running = new ArrayList<>();
                for (int i = 0; i < THREADS; i++) {
                    int index = round * THREADS + i;
                    running.add(pool.submit(() -> {
                        signIn();
                        try {
                            together.await();
                            job.run(index);
                        } finally {
                            TenantContext.clear();
                            SecurityContextHolder.clearContext();
                        }
                        return null;
                    }));
                }
                for (Future<?> future : running) {
                    try {
                        future.get(60, TimeUnit.SECONDS);
                    } catch (java.util.concurrent.ExecutionException e) {
                        failures.add(e.getCause().toString());
                    }
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(0, failures.size(), () -> failures.size() + " jobs failed, first: " + failures.get(0));
    }

    private void signIn() {
        TenantContext.setStoreId(storeId);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                admin, null, List.of(new SimpleGrantedAuthority("ROLE_ADMINISTRATOR"))));
    }

    private Long emptyProduct(String name) {
        return productFacade.createProduct(new CreateProductCommand(name + "-" + storeId, null, name,
                categoryFacade.listAll().get(0).id(), null, BigDecimal.valueOf(500), BigDecimal.valueOf(1000),
                0, 0, null, null, BigDecimal.ZERO, null)).id();
    }

    private Long product(String name) {
        Long id = emptyProduct(name);
        inventoryFacade.registerMovement(id, "ENTRY", STOCK, "initial stock");
        return id;
    }

    private SaleDto sell(Long one, Long other) {
        return saleFacade.registerSale(new CreateSaleCommand(null, BigDecimal.valueOf(5000), false,
                List.of(new CreateSaleItemCommand(one, 1), new CreateSaleItemCommand(other, 1)), "CASH"));
    }

    private SaleDto sellOnCredit(Long customerId) {
        return sellOnCredit(customerId, first);
    }

    private SaleDto sellOnCredit(Long customerId, Long productId) {
        return saleFacade.registerSale(new CreateSaleCommand(customerId, BigDecimal.ZERO, false,
                List.of(new CreateSaleItemCommand(productId, 1)), "CREDIT", null, null));
    }

    private static CreatePurchaseItemCommand line(Long productId) {
        return new CreatePurchaseItemCommand(productId, 1, BigDecimal.valueOf(500), null, null, null);
    }

    private int stock(Long productId) {
        return productFacade.getById(productId).orElseThrow().quantityAvailable();
    }
}
