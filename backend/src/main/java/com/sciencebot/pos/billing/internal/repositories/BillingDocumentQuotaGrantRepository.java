package com.sciencebot.pos.billing.internal.repositories;

import com.sciencebot.pos.billing.internal.entities.BillingDocumentQuotaGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface BillingDocumentQuotaGrantRepository extends JpaRepository<BillingDocumentQuotaGrant, Long> {

    List<BillingDocumentQuotaGrant> findByPlanStoreIdAndPeriodStartOrderByIdAsc(Long planStoreId, LocalDateTime periodStart);

    @Query("SELECT COALESCE(SUM(g.documents), 0) FROM BillingDocumentQuotaGrant g "
            + "WHERE g.planStoreId = :planStoreId AND g.periodStart = :periodStart")
    long sumDocuments(@Param("planStoreId") Long planStoreId, @Param("periodStart") LocalDateTime periodStart);
}
