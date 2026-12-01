package com.sciencebot.pos.stores.internal.repositories;

import com.sciencebot.pos.stores.internal.entities.PlanExtraPack;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PlanExtraPackRepository extends JpaRepository<PlanExtraPack, Long> {

    /** Packs of every plan, grouped by plan and from fewer to more documents (one query for the whole catalog). */
    List<PlanExtraPack> findAllByOrderByPlanCodeAscDocumentsAsc();

    List<PlanExtraPack> findByPlanCodeOrderByDocumentsAsc(String planCode);

    /**
     * Deletes every pack of the plan in one statement (it runs right away, before any later insert of the same
     * (plan, documents)). Pending changes are flushed first. The caller holds the plan row lock.
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM PlanExtraPack p WHERE p.planCode = :code")
    void deleteByPlanCode(@Param("code") String code);
}
