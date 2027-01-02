package com.sciencebot.pos.subscriptions.internal.repositories;

import com.sciencebot.pos.subscriptions.PlanPaymentChannel;
import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import com.sciencebot.pos.subscriptions.internal.entities.PlanRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PlanRequestRepository extends JpaRepository<PlanRequest, Long> {
    /** The open request of a store, if any (a store has at most one PENDING request). */
    Optional<PlanRequest> findFirstByStoreIdAndStatus(Long storeId, PlanRequestStatus status);

    Optional<PlanRequest> findByIdAndStoreId(Long id, Long storeId);

    List<PlanRequest> findByStatus(PlanRequestStatus status);

    Page<PlanRequest> findByStatusInAndPaymentChannelIn(Collection<PlanRequestStatus> statuses,
                                                        Collection<PlanPaymentChannel> channels, Pageable pageable);

    /**
     * APPROVED requests (of any store) whose payment reference equals {@code reference} ignoring case and
     * leading/trailing spaces on both sides, newest approval first; the page caps the result. Back office only:
     * it exists to warn before approving twice with the same payment. The table is small, so there is no index.
     */
    @Query("select r from PlanRequest r where r.status = com.sciencebot.pos.subscriptions.PlanRequestStatus.APPROVED "
            + "and lower(trim(r.paymentReference)) = lower(trim(:reference)) order by r.reviewedAt desc, r.id desc")
    List<PlanRequest> findApprovedByReference(@Param("reference") String reference, Pageable pageable);

    /** How many APPROVED requests (of any store) {@link #findApprovedByReference} would find, without the cap. */
    @Query("select count(r) from PlanRequest r where r.status = com.sciencebot.pos.subscriptions.PlanRequestStatus.APPROVED "
            + "and lower(trim(r.paymentReference)) = lower(trim(:reference))")
    long countApprovedByReference(@Param("reference") String reference);

    /**
     * The store of a request without loading the entity: the caller locks the store's subscription next and only
     * then loads the request, so it never works with a copy read before the lock.
     */
    @Query("select r.storeId from PlanRequest r where r.id = :id")
    Optional<Long> findStoreIdById(@Param("id") Long id);
}
