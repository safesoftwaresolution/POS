package com.sciencebot.pos.payments.internal.repositories;

import com.sciencebot.pos.payments.PaymentStatus;
import com.sciencebot.pos.payments.internal.entities.PaymentAttempt;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, Long> {

    Optional<PaymentAttempt> findByReferenceAndStoreId(String reference, Long storeId);

    /** Write lock on the attempt: the first read of every apply, so concurrent applies of one payment run in turn. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PaymentAttempt a where a.reference = :reference")
    Optional<PaymentAttempt> lockByReference(@Param("reference") String reference);

    boolean existsByStoreIdAndPurposeAndPurposeIdAndStatusAndProviderTransactionIdIsNotNull(
            Long storeId, String purpose, Long purposeId, PaymentStatus status);

    /** PENDING attempts the user already took to the provider, not touched since {@code idleBefore}, recent enough. */
    @Query("select a from PaymentAttempt a where a.status = com.sciencebot.pos.payments.PaymentStatus.PENDING "
            + "and a.providerTransactionId is not null and a.updatedAt < :idleBefore and a.createdAt > :createdAfter "
            + "order by a.updatedAt")
    List<PaymentAttempt> findReconcilable(@Param("idleBefore") LocalDateTime idleBefore,
                                          @Param("createdAfter") LocalDateTime createdAfter);
}
