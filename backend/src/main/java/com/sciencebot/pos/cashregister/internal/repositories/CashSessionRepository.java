package com.sciencebot.pos.cashregister.internal.repositories;

import com.sciencebot.pos.cashregister.CashSessionStatus;
import com.sciencebot.pos.cashregister.internal.entities.CashSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

public interface CashSessionRepository extends JpaRepository<CashSession, Long> {

    Optional<CashSession> findByIdAndStoreId(Long id, Long storeId);

    Optional<CashSession> findByStoreIdAndOpenUserId(Long storeId, Long openUserId);

    /**
     * Touches an OPEN session in one atomic statement. The row lock it takes is held until the caller's transaction
     * ends, so a concurrent close waits for it; 0 rows means the session is no longer open. Never
     * {@code clearAutomatically}: it runs inside the sale transaction and would drop its entities.
     */
    @Modifying
    @Query("update CashSession s set s.lastActivityAt = :now where s.id = :id and s.storeId = :storeId and s.status = :open")
    int touchIfOpen(@Param("id") Long id, @Param("storeId") Long storeId, @Param("now") LocalDateTime now, @Param("open") CashSessionStatus open);

    /** Flips OPEN to CLOSED atomically; 0 rows means somebody else closed it first. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CashSession s set s.status = :closed, s.openUserId = null, s.closedAt = :now, s.closedByUserId = :by "
            + "where s.id = :id and s.storeId = :storeId and s.status = :open")
    int closeIfOpen(@Param("id") Long id, @Param("storeId") Long storeId, @Param("now") LocalDateTime now, @Param("by") Long by,
                    @Param("open") CashSessionStatus open, @Param("closed") CashSessionStatus closed);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CashSession s set s.expectedCash = :expected, s.countedCash = :counted, s.difference = :difference, "
            + "s.note = :note where s.id = :id and s.storeId = :storeId")
    int freeze(@Param("id") Long id, @Param("storeId") Long storeId, @Param("expected") BigDecimal expected, @Param("counted") BigDecimal counted,
               @Param("difference") BigDecimal difference, @Param("note") String note);
}
