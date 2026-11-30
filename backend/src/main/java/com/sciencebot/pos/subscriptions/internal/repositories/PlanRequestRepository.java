package com.sciencebot.pos.subscriptions.internal.repositories;

import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import com.sciencebot.pos.subscriptions.internal.entities.PlanRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PlanRequestRepository extends JpaRepository<PlanRequest, Long> {
    /** The open request of a store, if any (a store has at most one PENDING request). */
    Optional<PlanRequest> findFirstByStoreIdAndStatus(Long storeId, PlanRequestStatus status);

    Optional<PlanRequest> findByIdAndStoreId(Long id, Long storeId);

    Page<PlanRequest> findByStatus(PlanRequestStatus status, Pageable pageable);

    /**
     * The store of a request without loading the entity: the caller locks the store's subscription next and only
     * then loads the request, so it never works with a copy read before the lock.
     */
    @Query("select r.storeId from PlanRequest r where r.id = :id")
    Optional<Long> findStoreIdById(@Param("id") Long id);
}
