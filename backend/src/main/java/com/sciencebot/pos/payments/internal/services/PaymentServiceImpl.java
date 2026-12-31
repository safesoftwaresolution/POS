package com.sciencebot.pos.payments.internal.services;

import com.sciencebot.pos.payments.CheckoutDto;
import com.sciencebot.pos.payments.CreateCheckoutCommand;
import com.sciencebot.pos.payments.PaymentFacade;
import com.sciencebot.pos.payments.PaymentPurposes;
import com.sciencebot.pos.payments.PaymentStatus;
import com.sciencebot.pos.payments.PaymentSyncDto;
import com.sciencebot.pos.payments.internal.config.WompiProperties;
import com.sciencebot.pos.payments.internal.entities.PaymentAttempt;
import com.sciencebot.pos.payments.internal.repositories.PaymentAttemptRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
class PaymentServiceImpl implements PaymentFacade {

    static final String DISABLED_MESSAGE = "Los pagos en línea no están disponibles";
    static final String IN_PROGRESS_MESSAGE = "Ya hay un pago en proceso para esta solicitud";
    static final String CURRENCY = "COP";

    private static final Pattern TRANSACTION_ID = Pattern.compile("[A-Za-z0-9-]{1,64}");

    private final WompiProperties properties;
    private final WompiSignatures signatures;
    private final WompiClient client;
    private final PaymentApplier applier;
    private final PaymentAttemptRepository attempts;
    private final Clock clock;
    private final String frontendUrl;

    PaymentServiceImpl(WompiProperties properties, WompiSignatures signatures, WompiClient client,
                       PaymentApplier applier, PaymentAttemptRepository attempts, Clock clock,
                       @Value("${app.frontend-url:http://localhost:3000}") String frontendUrl) {
        this.properties = properties;
        this.signatures = signatures;
        this.client = client;
        this.applier = applier;
        this.attempts = attempts;
        this.clock = clock;
        this.frontendUrl = frontendUrl;
    }

    @Override
    public boolean isOnlinePaymentEnabled() {
        return properties.enabled();
    }

    @Override
    @Transactional
    public CheckoutDto createCheckout(CreateCheckoutCommand command) {
        requireEnabled();
        if (command == null || command.purpose() == null || command.purposeId() == null || command.storeId() == null
                || command.amount() == null) {
            throw new IllegalArgumentException("El pago necesita propósito, referencia del propósito, local y monto");
        }
        String prefix = referencePrefix(command.purpose());
        long amountInCents = toCents(command.amount());
        if (attempts.existsByStoreIdAndPurposeAndPurposeIdAndStatusAndProviderTransactionIdIsNotNull(
                command.storeId(), command.purpose(), command.purposeId(), PaymentStatus.PENDING)) {
            throw new IllegalStateException(IN_PROGRESS_MESSAGE);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        PaymentAttempt attempt = new PaymentAttempt();
        attempt.setReference(prefix + "-" + command.purposeId() + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase());
        attempt.setPurpose(command.purpose());
        attempt.setPurposeId(command.purposeId());
        attempt.setStoreId(command.storeId());
        attempt.setAmountInCents(amountInCents);
        attempt.setCurrency(CURRENCY);
        attempt.setEnvironment(properties.environment().name());
        attempt.setStatus(PaymentStatus.PENDING);
        attempt.setCreatedBy(command.createdBy());
        attempt.setCreatedAt(now);
        attempt.setUpdatedAt(now);
        attempts.save(attempt);

        return new CheckoutDto(attempt.getReference(), checkoutUrl(attempt), amountInCents, CURRENCY);
    }

    @Override
    public PaymentSyncDto syncTransaction(Long storeId, String transactionId) {
        requireEnabled();
        if (transactionId == null || !TRANSACTION_ID.matcher(transactionId).matches()) {
            throw new IllegalArgumentException("El identificador de la transacción no es válido");
        }
        // No database transaction is open here: the provider call can take its time without holding a connection.
        WompiTransaction transaction = client.fetchTransaction(transactionId);
        // Never reveal whether the reference belongs to another store: same 404 either way.
        attempts.findByReferenceAndStoreId(transaction.reference(), storeId)
                .orElseThrow(() -> new EntityNotFoundException("No se encontró el pago"));
        return applier.apply(transaction).orElseThrow(() -> new EntityNotFoundException("No se encontró el pago"));
    }

    private void requireEnabled() {
        if (!properties.enabled()) {
            throw new IllegalStateException(DISABLED_MESSAGE);
        }
    }

    private static String referencePrefix(String purpose) {
        if (PaymentPurposes.PLAN_REQUEST.equals(purpose)) {
            return "PLAN";
        }
        throw new IllegalArgumentException("Propósito de pago desconocido");
    }

    private static long toCents(BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("El monto a pagar debe ser mayor a cero");
        }
        try {
            return amount.movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("El monto a pagar no tiene un valor válido en centavos");
        }
    }

    private String checkoutUrl(PaymentAttempt attempt) {
        String base = properties.checkoutUrl();
        String separator = base.contains("?") ? "&" : "?";
        return base + separator
                + "public-key=" + encode(properties.publicKey())
                + "&currency=" + encode(attempt.getCurrency())
                + "&amount-in-cents=" + attempt.getAmountInCents()
                + "&reference=" + encode(attempt.getReference())
                + "&signature:integrity=" + encode(signatures.integritySignature(
                        attempt.getReference(), attempt.getAmountInCents(), attempt.getCurrency()))
                + "&redirect-url=" + encode(redirectUrl());
    }

    private String redirectUrl() {
        String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        return base + "/plan";
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
