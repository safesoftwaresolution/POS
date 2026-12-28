package com.sciencebot.pos.cashregister;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.users.CreateUserCommand;
import com.sciencebot.pos.users.UserFacade;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/** Cash sessions with real beans on H2: one per user, independent between users, frozen at close. */
@SpringBootTest
class CashRegisterServiceIntegrationTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(9500);

    @Autowired
    private CashRegisterFacade cashRegister;
    @Autowired
    private UserFacade userFacade;
    @Autowired
    private JdbcTemplate jdbc;

    private Long storeId;
    private String ana;
    private String luis;
    private String admin;

    @BeforeEach
    void setUp() {
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
        ana = createUser("ana", "SELLER");
        luis = createUser("luis", "SELLER");
        admin = createUser("admin", "ADMINISTRATOR");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from cash_session_totals where session_id in (select id from cash_sessions where store_id = ?)", storeId);
        jdbc.update("delete from cash_sessions where store_id = ?", storeId);
        jdbc.update("delete from cash_register_settings where store_id = ?", storeId);
        jdbc.update("delete from audit_log where store_id = ?", storeId);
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

    private static OpenCashSessionCommand floatOf(String amount) {
        return new OpenCashSessionCommand(new BigDecimal(amount));
    }

    @Test
    void twoSellersOfTheSameStoreOpenTheirOwnSessionsAtTheSameTime() {
        loginAs(ana, "SELLER");
        CashSessionDto anas = cashRegister.open(floatOf("50000"));
        loginAs(luis, "SELLER");
        CashSessionDto luiss = cashRegister.open(floatOf("20000"));

        assertNotEquals(anas.id(), luiss.id());
        assertEquals(CashSessionStatus.OPEN, anas.status());
        assertEquals(0, new BigDecimal("20000").compareTo(luiss.expectedCash()));
        assertEquals(luiss.id(), cashRegister.current().orElseThrow().id());
        loginAs(ana, "SELLER");
        assertEquals(anas.id(), cashRegister.current().orElseThrow().id());
    }

    @Test
    void aUserCannotOpenASecondSessionWhileOneIsOpen() {
        loginAs(ana, "SELLER");
        cashRegister.open(floatOf("0"));

        assertThrows(IllegalStateException.class, () -> cashRegister.open(floatOf("100")));
    }

    @Test
    void openingNeedsANonNegativeFloat() {
        loginAs(ana, "SELLER");
        assertThrows(IllegalArgumentException.class, () -> cashRegister.open(new OpenCashSessionCommand(null)));
        assertThrows(IllegalArgumentException.class, () -> cashRegister.open(floatOf("-1")));
    }

    @Test
    void twoSimultaneousOpensOfTheSameUserLeaveExactlyOneSession() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> open = () -> {
            TenantContext.setStoreId(storeId);
            loginAs(ana, "SELLER");
            start.await();
            try {
                cashRegister.open(floatOf("1000"));
                return true;
            } catch (IllegalStateException e) {
                return false;
            } finally {
                SecurityContextHolder.clearContext();
                TenantContext.clear();
            }
        };
        Future<Boolean> a = pool.submit(open);
        Future<Boolean> b = pool.submit(open);
        start.countDown();
        int opened = (a.get(10, TimeUnit.SECONDS) ? 1 : 0) + (b.get(10, TimeUnit.SECONDS) ? 1 : 0);
        pool.shutdown();

        assertEquals(1, opened);
        assertEquals(1, jdbc.queryForObject("select count(*) from cash_sessions where store_id = ?", Integer.class, storeId));
    }

    @Test
    void closingWithTheExactCashNeedsNoNoteAndFreezesTheNumbers() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(floatOf("50000"));

        CashSessionDto closed = cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("50000"), null));

        assertEquals(CashSessionStatus.CLOSED, closed.status());
        assertEquals(0, BigDecimal.ZERO.compareTo(closed.difference()));
        assertEquals(0, new BigDecimal("50000").compareTo(closed.expectedCash()));
        assertTrue(cashRegister.current().isEmpty());
    }

    @Test
    void aDifferenceNeedsANoteAndTheSessionStaysOpenIfItIsMissing() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(floatOf("50000"));

        assertThrows(IllegalArgumentException.class,
                () -> cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("48000"), "  ")));
        assertEquals(CashSessionStatus.OPEN, cashRegister.getById(open.id()).status());

        CashSessionDto closed = cashRegister.close(open.id(),
                new CloseCashSessionCommand(new BigDecimal("48000"), "Faltaron 2.000 de un vuelto"));
        assertEquals(0, new BigDecimal("-2000").compareTo(closed.difference()));
        assertEquals("Faltaron 2.000 de un vuelto", closed.note());
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from audit_log where entity_type = 'CASH_SESSION' and entity_id = ?", Integer.class, open.id()));
    }

    @Test
    void closingTwiceReturnsTheFirstCloseUntouched() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(floatOf("1000"));
        CashSessionDto first = cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("1000"), null));

        CashSessionDto second = cashRegister.close(open.id(), new CloseCashSessionCommand(new BigDecimal("5"), "otra vez"));

        assertEquals(first.closedAt(), second.closedAt());
        assertEquals(0, new BigDecimal("1000").compareTo(second.countedCash()));
    }

    @Test
    void onlyTheOwnerClosesAndOnlyAnAdministratorForcesTheClose() {
        loginAs(ana, "SELLER");
        CashSessionDto anas = cashRegister.open(floatOf("1000"));

        loginAs(luis, "SELLER");
        assertThrows(AccessDeniedException.class,
                () -> cashRegister.close(anas.id(), new CloseCashSessionCommand(new BigDecimal("1000"), null)));

        loginAs(admin, "ADMINISTRATOR");
        assertThrows(IllegalArgumentException.class,
                () -> cashRegister.forceClose(anas.id(), new CloseCashSessionCommand(new BigDecimal("1000"), null)));
        CashSessionDto forced = cashRegister.forceClose(anas.id(),
                new CloseCashSessionCommand(new BigDecimal("1000"), "Se fue sin cerrar"));

        assertEquals(CashSessionStatus.CLOSED, forced.status());
        assertEquals(admin, forced.closedByUsername());
        assertEquals(ana, forced.username());
    }

    @Test
    void aSellerOnlySeesTheirOwnSessionsWhileTheAdministratorSeesAll() {
        loginAs(ana, "SELLER");
        CashSessionDto anas = cashRegister.open(floatOf("1000"));
        loginAs(luis, "SELLER");
        CashSessionDto luiss = cashRegister.open(floatOf("2000"));

        assertThrows(EntityNotFoundException.class, () -> cashRegister.getById(anas.id()));
        var mine = cashRegister.list(null, null, anas.userId(), null, PageRequest.of(0, 20));
        assertEquals(1, mine.getTotalElements());
        assertEquals(luiss.id(), mine.getContent().get(0).id());

        loginAs(admin, "ADMINISTRATOR");
        assertEquals(2, cashRegister.list(null, null, null, null, PageRequest.of(0, 20)).getTotalElements());
        assertEquals(1, cashRegister.list(null, null, null, CashSessionStatus.OPEN, PageRequest.of(0, 20).withPage(0))
                .getContent().stream().filter(s -> s.id().equals(anas.id())).count());
    }

    @Test
    void aSessionOfAnotherStoreDoesNotExist() {
        loginAs(ana, "SELLER");
        CashSessionDto anas = cashRegister.open(floatOf("1000"));

        TenantContext.setStoreId(storeId + 100_000);
        loginAs(admin, "ADMINISTRATOR");
        assertThrows(EntityNotFoundException.class, () -> cashRegister.getById(anas.id()));
        assertThrows(EntityNotFoundException.class,
                () -> cashRegister.forceClose(anas.id(), new CloseCashSessionCommand(BigDecimal.ZERO, "x")));
    }

    @Test
    void theConsolidatedViewAddsUpEverySessionOfTheStore() {
        loginAs(ana, "SELLER");
        CashSessionDto anas = cashRegister.open(floatOf("50000"));
        cashRegister.close(anas.id(), new CloseCashSessionCommand(new BigDecimal("49000"), "faltante"));
        loginAs(luis, "SELLER");
        cashRegister.open(floatOf("20000"));

        loginAs(admin, "ADMINISTRATOR");
        CashSummaryDto summary = cashRegister.summary(LocalDateTime.now().minusDays(1), LocalDateTime.now().plusDays(1));

        assertEquals(2, summary.sessions().size());
        assertEquals(1, summary.openSessions());
        assertEquals(0, new BigDecimal("70000").compareTo(summary.expectedCash()));
        assertEquals(0, new BigDecimal("49000").compareTo(summary.countedCash()));
        assertEquals(0, new BigDecimal("-1000").compareTo(summary.netDifference()));
    }

    @Test
    void attachingLinksTheOpenSessionAndIsEmptyWithoutOneWhenNotRequired() {
        loginAs(ana, "SELLER");
        Long anaId = userFacade.findByUsername(ana).orElseThrow().id();
        assertTrue(cashRegister.attachToOpenSession(anaId).isEmpty());

        CashSessionDto open = cashRegister.open(floatOf("0"));
        assertEquals(open.id(), cashRegister.attachToOpenSession(anaId).orElseThrow());
    }

    @Test
    void whenTheStoreRequiresItAnOperationWithoutSessionIsRejected() {
        jdbc.update("insert into cash_register_settings(store_id, required, updated_at) values (?, true, current_timestamp)", storeId);
        loginAs(ana, "SELLER");
        Long anaId = userFacade.findByUsername(ana).orElseThrow().id();

        assertThrows(CashSessionRequiredException.class, () -> cashRegister.attachToOpenSession(anaId));

        CashSessionDto open = cashRegister.open(floatOf("0"));
        assertEquals(open.id(), cashRegister.attachToOpenSession(anaId).orElseThrow());
        cashRegister.close(open.id(), new CloseCashSessionCommand(BigDecimal.ZERO, null));
        assertThrows(CashSessionRequiredException.class, () -> cashRegister.attachToOpenSession(anaId));
    }

    @Test
    void anOpenSessionOlderThanTheLimitIsMarkedStaleAndBlocksOpeningAnother() {
        loginAs(ana, "SELLER");
        CashSessionDto open = cashRegister.open(floatOf("0"));
        jdbc.update("update cash_sessions set opened_at = ? where id = ?", LocalDateTime.now().minusHours(48), open.id());

        assertTrue(cashRegister.current().orElseThrow().stale());
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> cashRegister.open(floatOf("0")));
        assertTrue(e.getMessage().contains("ciérrala"));
    }
}
