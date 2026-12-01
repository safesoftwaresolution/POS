package com.sciencebot.pos.stores.internal.repositories;

import com.sciencebot.pos.stores.internal.entities.PlanEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PlanRepository extends JpaRepository<PlanEntity, String> {
    List<PlanEntity> findAllByOrderBySortOrderAsc();

    /**
     * The plan row locked for the rest of the transaction, so edits of the same plan run one at a time. It must be
     * the first read of that plan in the transaction: a plan already loaded would come back stale.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PlanEntity p WHERE p.code = :code")
    Optional<PlanEntity> findByCodeForUpdate(@Param("code") String code);
}
