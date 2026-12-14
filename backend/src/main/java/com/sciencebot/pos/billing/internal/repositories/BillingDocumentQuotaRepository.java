package com.sciencebot.pos.billing.internal.repositories;

import com.sciencebot.pos.billing.internal.entities.BillingDocumentQuota;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface BillingDocumentQuotaRepository extends JpaRepository<BillingDocumentQuota, Long> {

    /** Locks the pool row: quota checks of the same pool run one after another. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM BillingDocumentQuota q WHERE q.planStoreId = :planStoreId")
    Optional<BillingDocumentQuota> findByIdForUpdate(@Param("planStoreId") Long planStoreId);

    /**
     * Creates the pool unless it already exists, inside the caller's transaction: a concurrent creation waits and
     * then does nothing, it never fails or aborts the transaction (and never moves the anchor of an existing pool).
     * PostgreSQL syntax, which H2 accepts in its PostgreSQL mode (dev and test profiles).
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "INSERT INTO billing_document_quota (plan_store_id, period_anchor, created_at, updated_at) "
            + "VALUES (:planStoreId, :anchor, :anchor, :anchor) ON CONFLICT DO NOTHING", nativeQuery = true)
    int insertIfMissing(@Param("planStoreId") Long planStoreId, @Param("anchor") LocalDateTime anchor);
}
