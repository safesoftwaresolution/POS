package com.sciencebot.pos.cashregister;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.Optional;

/** Public API of the cash sessions. Everything runs inside the current store (TenantContext). */
public interface CashRegisterFacade {

    CashSessionDto open(OpenCashSessionCommand command);

    /** The caller's open session with its live totals. */
    Optional<CashSessionDto> current();

    CashSessionDto close(Long sessionId, CloseCashSessionCommand command);

    /** Administrator closes a session the owner left open. The note is mandatory. */
    CashSessionDto forceClose(Long sessionId, CloseCashSessionCommand command);

    CashSessionDto getById(Long sessionId);

    /** Records money put into or taken out of the caller's open drawer and returns it with the new totals. */
    CashSessionDto addMovement(CashMovementCommand command);

    /** Movements of a session, newest first; same visibility as {@link #getById}. */
    java.util.List<CashMovementDto> movements(Long sessionId);

    /** What the closing receipt of a session prints; same visibility as {@link #getById}. */
    CashClosingReportDto closingReport(Long sessionId);

    /** A SELLER only sees their own sessions; any other role sees the whole store. */
    Page<CashSessionDto> list(LocalDateTime from, LocalDateTime to, Long userId, CashSessionStatus status, Pageable pageable);

    CashSummaryDto summary(LocalDateTime from, LocalDateTime to);

    /**
     * For sales, cash credit payments and cash refunds: links the operation to the caller's open session and touches
     * it, so a concurrent close waits for this transaction. Empty when the user has none and the store does not
     * require it; throws {@link CashSessionRequiredException} when it does, {@link CashSessionClosedException} if
     * the session closed in the meantime. Call it inside the transaction of the operation.
     */
    Optional<Long> attachToOpenSession(Long userId);

    /**
     * For corrections of a sale: true when that session of the current store is still open, locking it until the
     * caller's transaction ends so it cannot be closed in between.
     */
    boolean lockIfOpen(Long sessionId);

    CashRegisterAccessDto getAccess(Long storeId);

    /** Only the platform administrator changes it. */
    CashRegisterAccessDto setRequired(Long storeId, boolean required);
}
