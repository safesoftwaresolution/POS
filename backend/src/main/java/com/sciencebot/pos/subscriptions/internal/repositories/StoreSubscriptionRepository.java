package com.sciencebot.pos.subscriptions.internal.repositories;

import com.sciencebot.pos.subscriptions.internal.entities.StoreSubscription;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface StoreSubscriptionRepository extends JpaRepository<StoreSubscription, Long> {

    /**
     * Loads the subscription of a store holding a write lock until the transaction ends. Every change of a store's
     * plan requests or period takes this lock first, so those changes run one at a time per store. Call it before
     * the transaction loads anything else of that store: a row read earlier would come back stale from the
     * persistence context.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StoreSubscription s where s.storeId = :storeId")
    Optional<StoreSubscription> findByIdForUpdate(@Param("storeId") Long storeId);

    /**
     * Stores that may need a reminder: a period end (never a courtesy) that is at or before {@code limit}, leaving
     * out the ones already warned about their final state (READ_ONLY) for that very period so the list does not
     * grow forever. Cross-store on purpose (daily platform job); the job re-reads each row under lock and decides.
     */
    @Query("select s.storeId from StoreSubscription s where s.currentPeriodEnd is not null "
            + "and s.currentPeriodEnd <= :limit "
            + "and (s.lastNotifiedState is null or s.lastNotifiedState <> 'READ_ONLY' "
            + "or s.lastNotifiedPeriodEnd is null or s.lastNotifiedPeriodEnd <> s.currentPeriodEnd) "
            + "order by s.storeId")
    List<Long> findStoreIdsEndingBefore(@Param("limit") LocalDateTime limit);
}
