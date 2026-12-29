package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.CheckoutDto;
import com.sciencebot.pos.payments.CreateCheckoutCommand;
import com.sciencebot.pos.payments.PaymentApprovedEvent;
import com.sciencebot.pos.payments.PaymentFacade;
import com.sciencebot.pos.payments.PaymentProviderUnavailableException;
import com.sciencebot.pos.payments.PaymentPurposes;
import com.sciencebot.pos.payments.PaymentStatus;
import com.sciencebot.pos.payments.PaymentSyncDto;
import com.sciencebot.pos.payments.internal.entities.PaymentAttempt;
import com.sciencebot.pos.payments.internal.repositories.PaymentAttemptRepository;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Online payments enabled with sandbox keys, against the real (H2) database and the real security chain. Wompi itself
 * is replaced by a mock of the client. The tests run with no test transaction so each call commits on its own.
 */
@SpringBootTest(properties = {
        "payments.wompi.enabled=true",
        "payments.wompi.environment=sandbox",
        "payments.wompi.public-key=pub_test_PUBLIC",
        "payments.wompi.private-key=prv_test_PRIVATE",
        "payments.wompi.events-secret=test_events_SECRET",
        "payments.wompi.integrity-secret=test_integrity_SECRET",
        "app.frontend-url=https://app.example.test/"})
@AutoConfigureMockMvc
@Import(PaymentsIntegrationTest.EventRecorder.class)
class PaymentsIntegrationTest {

    private static final String EVENTS_SECRET = "test_events_SECRET";
    private static final String ENDPOINT = "/api/v1/payments/wompi/events";

    @TestConfiguration
    static class EventRecorder {
        static final List<PaymentApprovedEvent> EVENTS = new CopyOnWriteArrayList<>();
        static final AtomicBoolean FAIL = new AtomicBoolean();

        @EventListener
        void on(PaymentApprovedEvent event) {
            if (FAIL.get()) {
                throw new IllegalStateException("listener failed");
            }
            EVENTS.add(event);
        }
    }

    @Autowired private PaymentFacade facade;
    @Autowired private PaymentApplier applier;
    @Autowired private PaymentAttemptRepository attempts;
    @Autowired private StoreFacade storeFacade;
    @Autowired private JdbcClient jdbc;
    @Autowired private MockMvc mvc;
    @MockitoBean private WompiClient client;

    private StoreDto store;
    private StoreDto otherStore;

    @BeforeEach
    void createStores() {
        EventRecorder.EVENTS.clear();
        store = newStore();
        otherStore = newStore();
    }

    @AfterEach
    void cleanUp() {
        EventRecorder.FAIL.set(false);
        for (StoreDto s : List.of(store, otherStore)) {
            jdbc.sql("DELETE FROM payment_attempts WHERE store_id = ?").param(s.id()).update();
            storeFacade.deleteStore(s.id(), s.name());
        }
    }

    private StoreDto newStore() {
        StoreDto created = storeFacade.createStore(new CreateStoreCommand("Tienda pagos " + System.nanoTime(), null,
                null, "pay" + System.nanoTime() + "@payments.test", null, null, null));
        storeFacade.changeStatus(created.id(), "ACTIVE");
        return created;
    }

    private PaymentAttempt attempt(Long storeId, long purposeId, long cents, PaymentStatus status, String txId,
                                   LocalDateTime updatedAt) {
        PaymentAttempt a = new PaymentAttempt();
        a.setReference("PLAN-" + purposeId + "-" + System.nanoTime());
        a.setPurpose(PaymentPurposes.PLAN_REQUEST);
        a.setPurposeId(purposeId);
        a.setStoreId(storeId);
        a.setAmountInCents(cents);
        a.setCurrency("COP");
        a.setEnvironment("SANDBOX");
        a.setStatus(status);
        a.setProviderTransactionId(txId);
        a.setCreatedAt(updatedAt);
        a.setUpdatedAt(updatedAt);
        return attempts.save(a);
    }

    private PaymentAttempt pending(long cents) {
        return attempt(store.id(), 1L, cents, PaymentStatus.PENDING, null, LocalDateTime.now());
    }

    private static WompiTransaction tx(PaymentAttempt a, String id, String status, long cents) {
        return new WompiTransaction(id, a.getReference(), status, cents, "COP", "CARD", "msg");
    }

    private PaymentAttempt reload(PaymentAttempt a) {
        return attempts.findById(a.getId()).orElseThrow();
    }

    // ---------------------------------------------------------------- apply (S7)

    @Test
    void sameApprovedTwice_publishesOneEvent_andStaysApproved() {
        PaymentAttempt a = pending(500000);

        applier.apply(tx(a, "TX-1", "APPROVED", 500000));
        applier.apply(tx(a, "TX-1", "APPROVED", 500000));

        PaymentAttempt after = reload(a);
        assertEquals(PaymentStatus.APPROVED, after.getStatus());
        assertEquals("TX-1", after.getProviderTransactionId());
        assertEquals("CARD", after.getPaymentMethodType());
        assertNotNull(after.getFinalizedAt());
        assertEquals(1, EventRecorder.EVENTS.size());
        PaymentApprovedEvent event = EventRecorder.EVENTS.get(0);
        assertEquals(a.getReference(), event.reference());
        assertEquals(PaymentPurposes.PLAN_REQUEST, event.purpose());
        assertEquals(1L, event.purposeId());
        assertEquals(store.id(), event.storeId());
        assertEquals(500000L, event.amountInCents());
        assertEquals("TX-1", event.providerTransactionId());
    }

    @Test
    void aFinalStateNeverChanges_aLaterDeclinedDoesNotUndoAnApproval() {
        PaymentAttempt a = pending(500000);
        applier.apply(tx(a, "TX-1", "APPROVED", 500000));

        applier.apply(tx(a, "TX-2", "DECLINED", 500000));

        PaymentAttempt after = reload(a);
        assertEquals(PaymentStatus.APPROVED, after.getStatus());
        assertEquals("TX-1", after.getProviderTransactionId());
        assertEquals(1, EventRecorder.EVENTS.size());
    }

    @Test
    void pendingFromTheProvider_savesTheTransaction_andStaysPending() {
        PaymentAttempt a = pending(500000);

        applier.apply(tx(a, "TX-1", "PENDING", 500000));

        PaymentAttempt after = reload(a);
        assertEquals(PaymentStatus.PENDING, after.getStatus());
        assertEquals("TX-1", after.getProviderTransactionId());
        assertNull(after.getFinalizedAt());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void declinedVoidedAndError_areFinalWithoutAnEvent() {
        for (String status : List.of("DECLINED", "VOIDED", "ERROR")) {
            PaymentAttempt a = pending(500000);
            applier.apply(tx(a, "TX-" + status + System.nanoTime(), status, 500000));
            PaymentAttempt after = reload(a);
            assertEquals(PaymentStatus.valueOf(status), after.getStatus());
            assertNotNull(after.getFinalizedAt());
        }
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    /** Wompi lets the payer retry in the same checkout: a new transaction (another id) with the same reference. */
    @Test
    void anApprovedRetryAfterAFailedTransaction_isApplied_andPublishesOneEvent() {
        for (String failure : List.of("DECLINED", "VOIDED", "ERROR")) {
            EventRecorder.EVENTS.clear();
            PaymentAttempt a = pending(500000);
            String retry = "TX-RETRY-" + System.nanoTime();
            applier.apply(tx(a, "TX-FAIL-" + System.nanoTime(), failure, 500000));

            PaymentSyncDto result = applier.apply(tx(a, retry, "APPROVED", 500000)).orElseThrow();
            applier.apply(tx(a, retry, "APPROVED", 500000));

            assertEquals(PaymentStatus.APPROVED, result.status(), failure);
            PaymentAttempt after = reload(a);
            assertEquals(PaymentStatus.APPROVED, after.getStatus());
            assertEquals(retry, after.getProviderTransactionId());
            assertNotNull(after.getFinalizedAt());
            assertEquals(1, EventRecorder.EVENTS.size());
            assertEquals(retry, EventRecorder.EVENTS.get(0).providerTransactionId());
        }
    }

    @Test
    void aPendingRetry_reopensTheAttempt_andALateFailureOfTheFirstTransactionDoesNotCloseIt() {
        PaymentAttempt a = pending(500000);
        applier.apply(tx(a, "TX-R1", "DECLINED", 500000));

        applier.apply(tx(a, "TX-R2", "PENDING", 500000));
        applier.apply(tx(a, "TX-R1", "DECLINED", 500000));

        PaymentAttempt reopened = reload(a);
        assertEquals(PaymentStatus.PENDING, reopened.getStatus());
        assertEquals("TX-R2", reopened.getProviderTransactionId(), "the reconciliation job must query the retry");
        assertNull(reopened.getFinalizedAt());

        applier.apply(tx(a, "TX-R2", "APPROVED", 500000));
        assertEquals(PaymentStatus.APPROVED, reload(a).getStatus());
        assertEquals(1, EventRecorder.EVENTS.size());
    }

    @Test
    void aRetryWithAnotherAmount_isMismatch_andNothingIsApproved() {
        PaymentAttempt a = pending(500000);
        applier.apply(tx(a, "TX-M1", "DECLINED", 500000));

        applier.apply(tx(a, "TX-M2", "APPROVED", 499999));

        assertEquals(PaymentStatus.MISMATCH, reload(a).getStatus());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void aSecondApprovedTransactionOfAnApprovedAttempt_changesNothing() {
        PaymentAttempt a = pending(500000);
        applier.apply(tx(a, "TX-D1", "APPROVED", 500000));

        applier.apply(tx(a, "TX-D2", "APPROVED", 500000));

        assertEquals("TX-D1", reload(a).getProviderTransactionId());
        assertEquals(1, EventRecorder.EVENTS.size());
    }

    @Test
    void amountOrCurrencyMismatch_isMismatch_andNothingIsApproved() {
        PaymentAttempt amount = pending(500000);
        PaymentAttempt currency = pending(500000);

        applier.apply(tx(amount, "TX-A", "APPROVED", 499999));
        applier.apply(new WompiTransaction("TX-B", currency.getReference(), "APPROVED", 500000, "USD", "CARD", null));

        assertEquals(PaymentStatus.MISMATCH, reload(amount).getStatus());
        assertEquals(PaymentStatus.MISMATCH, reload(currency).getStatus());
        assertNotNull(reload(amount).getFinalizedAt());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void unknownReference_changesNothing_andIsReportedEmpty() {
        assertTrue(applier.apply(new WompiTransaction("TX-1", "NOPE-REF", "APPROVED", 1, "COP", null, null)).isEmpty());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void concurrentAppliesOfTheSameApprovedTransaction_publishExactlyOneEvent() throws Exception {
        PaymentAttempt a = pending(500000);
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                return applier.apply(tx(a, "TX-CONC", "APPROVED", 500000));
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertEquals(1, EventRecorder.EVENTS.size(), "exactly one PaymentApprovedEvent");
        assertEquals(PaymentStatus.APPROVED, reload(a).getStatus());
    }

    @Test
    void eventListenerFailure_rollsBackTheAttempt_soItStaysPending() {
        PaymentAttempt a = pending(500000);
        EventRecorder.FAIL.set(true);

        assertThrows(IllegalStateException.class, () -> applier.apply(tx(a, "TX-1", "APPROVED", 500000)));

        PaymentAttempt after = reload(a);
        assertEquals(PaymentStatus.PENDING, after.getStatus());
        assertNull(after.getProviderTransactionId());
        assertNull(after.getFinalizedAt());
    }

    // ---------------------------------------------------------------- repository eligibility (S9)

    @Test
    void findReconcilable_returnsOnlyIdleRecentPendingAttemptsWithATransaction() {
        LocalDateTime now = LocalDateTime.now();
        PaymentAttempt eligible = attempt(store.id(), 10L, 1, PaymentStatus.PENDING, "TX-E" + System.nanoTime(),
                now.minusMinutes(10));
        attempt(store.id(), 11L, 1, PaymentStatus.PENDING, null, now.minusMinutes(10));              // abandoned
        attempt(store.id(), 12L, 1, PaymentStatus.PENDING, "TX-F" + System.nanoTime(), now.minusSeconds(30)); // too fresh
        attempt(store.id(), 13L, 1, PaymentStatus.APPROVED, "TX-G" + System.nanoTime(), now.minusMinutes(10));
        PaymentAttempt old = attempt(store.id(), 14L, 1, PaymentStatus.PENDING, "TX-H" + System.nanoTime(),
                now.minusDays(8));                                                                    // too old

        List<Long> ids = attempts.findReconcilable(now.minusMinutes(2), now.minusDays(7)).stream()
                .map(PaymentAttempt::getId).toList();

        assertTrue(ids.contains(eligible.getId()));
        assertFalse(ids.contains(old.getId()));
        assertEquals(1L, attempts.findReconcilable(now.minusMinutes(2), now.minusDays(7)).stream()
                .filter(x -> x.getStoreId().equals(store.id())).count());
    }

    // ---------------------------------------------------------------- checkout (S5, payments part)

    @Test
    void createCheckout_buildsAReferenceTheExactCentsAndASignedEncodedUrl() throws Exception {
        CheckoutDto checkout = facade.createCheckout(new CreateCheckoutCommand(PaymentPurposes.PLAN_REQUEST, 42L,
                store.id(), new BigDecimal("44900.50"), "admin"));

        assertTrue(checkout.reference().matches("PLAN-42-[A-Z0-9]{12}"), checkout.reference());
        assertEquals(4490050L, checkout.amountInCents());
        assertEquals("COP", checkout.currency());
        Map<String, String> query = query(checkout.checkoutUrl());
        assertTrue(checkout.checkoutUrl().startsWith("https://checkout.wompi.co/p/?"));
        assertEquals("pub_test_PUBLIC", query.get("public-key"));
        assertEquals("COP", query.get("currency"));
        assertEquals("4490050", query.get("amount-in-cents"));
        assertEquals(checkout.reference(), query.get("reference"));
        assertEquals(WompiSignatures.sha256Hex(checkout.reference() + "4490050" + "COP" + "test_integrity_SECRET"),
                query.get("signature:integrity"));
        assertEquals("https://app.example.test/plan", query.get("redirect-url"));
        assertTrue(checkout.checkoutUrl().contains("redirect-url=https%3A%2F%2Fapp.example.test%2Fplan"),
                "values are URL encoded");
        assertFalse(checkout.checkoutUrl().contains("prv_test_PRIVATE"));
        assertFalse(checkout.checkoutUrl().contains("test_integrity_SECRET"));

        PaymentAttempt saved = attempts.findByReferenceAndStoreId(checkout.reference(), store.id()).orElseThrow();
        assertEquals(PaymentStatus.PENDING, saved.getStatus());
        assertEquals("SANDBOX", saved.getEnvironment());
        assertEquals(store.id(), saved.getStoreId());
        assertEquals("admin", saved.getCreatedBy());
        assertNull(saved.getProviderTransactionId());
    }

    @Test
    void createCheckout_everyCallGetsANewReference_whileTheUserHasNotStartedPaying() {
        CreateCheckoutCommand command = new CreateCheckoutCommand(PaymentPurposes.PLAN_REQUEST, 43L, store.id(),
                new BigDecimal("1000"), "admin");

        assertNotEquals(facade.createCheckout(command).reference(), facade.createCheckout(command).reference());
    }

    @Test
    void createCheckout_withAPendingAttemptThatHasATransaction_isAConflict() {
        attempt(store.id(), 44L, 100000, PaymentStatus.PENDING, "TX-PSE" + System.nanoTime(), LocalDateTime.now());

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> facade.createCheckout(
                new CreateCheckoutCommand(PaymentPurposes.PLAN_REQUEST, 44L, store.id(), new BigDecimal("1000"), "a")));

        assertEquals("Ya hay un pago en proceso para esta solicitud", ex.getMessage());
    }

    @Test
    void createCheckout_rejectsFractionsOfACent_nonPositiveAmountsAndUnknownPurposes() {
        for (BigDecimal bad : List.of(new BigDecimal("10.001"), BigDecimal.ZERO, new BigDecimal("-5"))) {
            assertThrows(IllegalArgumentException.class, () -> facade.createCheckout(
                    new CreateCheckoutCommand(PaymentPurposes.PLAN_REQUEST, 45L, store.id(), bad, "a")));
        }
        assertThrows(IllegalArgumentException.class, () -> facade.createCheckout(
                new CreateCheckoutCommand("SALE", 45L, store.id(), new BigDecimal("10"), "a")));
    }

    // ---------------------------------------------------------------- sync (S8, payments part)

    @Test
    void sync_appliesTheTransactionOfTheStoreAttempt() {
        PaymentAttempt a = pending(500000);
        when(client.fetchTransaction("TX-1")).thenReturn(tx(a, "TX-1", "APPROVED", 500000));

        PaymentSyncDto result = facade.syncTransaction(store.id(), "TX-1");

        assertEquals(a.getReference(), result.reference());
        assertEquals(PaymentStatus.APPROVED, result.status());
        assertEquals(PaymentPurposes.PLAN_REQUEST, result.purpose());
        assertEquals(1L, result.purposeId());
        assertEquals(1, EventRecorder.EVENTS.size());
    }

    @Test
    void sync_aReferenceOfAnotherStore_isNotFound_andChangesNothing() {
        PaymentAttempt a = pending(500000);
        when(client.fetchTransaction("TX-1")).thenReturn(tx(a, "TX-1", "APPROVED", 500000));

        assertThrows(EntityNotFoundException.class, () -> facade.syncTransaction(otherStore.id(), "TX-1"));

        assertEquals(PaymentStatus.PENDING, reload(a).getStatus());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void sync_invalidTransactionId_isRejectedBeforeCallingWompi() {
        for (String bad : new String[] {null, "", " ", "a/b", "../x", "x".repeat(65), "tx 1"}) {
            assertThrows(IllegalArgumentException.class, () -> facade.syncTransaction(store.id(), bad));
        }
        verify(client, never()).fetchTransaction(anyString());
    }

    @Test
    void sync_wompiDown_isUnavailable() {
        when(client.fetchTransaction("TX-1")).thenThrow(new PaymentProviderUnavailableException("No se pudo consultar el pago en Wompi"));

        assertThrows(PaymentProviderUnavailableException.class, () -> facade.syncTransaction(store.id(), "TX-1"));
    }

    // ---------------------------------------------------------------- webhook (S6)

    private static String eventJson(String type, String environment, String reference, String txId, String status,
                                    long cents, String checksumOverride) {
        long timestamp = 1530291411L;
        String checksum = checksumOverride != null ? checksumOverride : WompiSignatures.sha256Hex(
                txId + status + cents + timestamp + EVENTS_SECRET);
        return """
                {"event":"%s","data":{"transaction":{"id":"%s","amount_in_cents":%d,"reference":"%s","currency":"COP",
                 "payment_method_type":"CARD","status":"%s","status_message":null}},
                 "environment":"%s",
                 "signature":{"properties":["transaction.id","transaction.status","transaction.amount_in_cents"],
                              "checksum":"%s"},
                 "timestamp":%d,"sent_at":"2018-07-20T16:45:05.000Z"}
                """.formatted(type, txId, cents, reference, status, environment, checksum, timestamp);
    }

    private org.springframework.test.web.servlet.ResultActions send(String body) throws Exception {
        return mvc.perform(post(ENDPOINT).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void webhook_validEvent_withoutJwt_approvesTheAttempt() throws Exception {
        PaymentAttempt a = pending(500000);

        send(eventJson("transaction.updated", "test", a.getReference(), "TX-W1", "APPROVED", 500000, null))
                .andExpect(status().isOk());

        assertEquals(PaymentStatus.APPROVED, reload(a).getStatus());
        assertEquals(1, EventRecorder.EVENTS.size());
    }

    @Test
    void webhook_sameEventDeliveredTwice_isIdempotent() throws Exception {
        PaymentAttempt a = pending(500000);
        String body = eventJson("transaction.updated", "test", a.getReference(), "TX-W1", "APPROVED", 500000, null);

        send(body).andExpect(status().isOk());
        send(body).andExpect(status().isOk());

        assertEquals(1, EventRecorder.EVENTS.size());
    }

    @Test
    void webhook_invalidChecksum_is401_andNothingChanges() throws Exception {
        PaymentAttempt a = pending(500000);

        send(eventJson("transaction.updated", "test", a.getReference(), "TX-W1", "APPROVED", 500000, "deadbeef"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("InvalidSignature"));

        PaymentAttempt after = reload(a);
        assertEquals(PaymentStatus.PENDING, after.getStatus());
        assertNull(after.getProviderTransactionId());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void webhook_theOtherEnvironment_is401_evenWithAValidChecksum() throws Exception {
        PaymentAttempt a = pending(500000);

        send(eventJson("transaction.updated", "prod", a.getReference(), "TX-W1", "APPROVED", 500000, null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("InvalidSignature"));

        assertEquals(PaymentStatus.PENDING, reload(a).getStatus());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void webhook_anotherEventType_is200_andChangesNothing() throws Exception {
        PaymentAttempt a = pending(500000);

        send(eventJson("nequi_token.updated", "test", a.getReference(), "TX-W1", "APPROVED", 500000, null))
                .andExpect(status().isOk());

        assertEquals(PaymentStatus.PENDING, reload(a).getStatus());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void webhook_unknownReference_is200_andChangesNothing() throws Exception {
        send(eventJson("transaction.updated", "test", "PLAN-0-UNKNOWN", "TX-W1", "APPROVED", 500000, null))
                .andExpect(status().isOk());

        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    @Test
    void webhook_unreadableJson_orMissingSignatureFields_is400() throws Exception {
        send("not json").andExpect(status().isBadRequest());
        send("{\"event\":\"transaction.updated\",\"data\":{}}").andExpect(status().isBadRequest());
        send("[]").andExpect(status().isBadRequest());
    }

    @Test
    void webhook_amountMismatch_isMismatch_andNoEvent() throws Exception {
        PaymentAttempt a = pending(500000);

        send(eventJson("transaction.updated", "test", a.getReference(), "TX-W1", "APPROVED", 1, null))
                .andExpect(status().isOk());

        assertEquals(PaymentStatus.MISMATCH, reload(a).getStatus());
        assertTrue(EventRecorder.EVENTS.isEmpty());
    }

    // ---------------------------------------------------------------- security chain

    @Test
    void otherApiV1Paths_stillRequireAJwt_andOnlyThePostWebhookIsPublic() throws Exception {
        mvc.perform(get("/api/v1/products")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/payments/wompi/other").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(ENDPOINT)).andExpect(status().isUnauthorized());
    }

    private static Map<String, String> query(String url) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            int eq = pair.indexOf('=');
            result.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return result;
    }
}
