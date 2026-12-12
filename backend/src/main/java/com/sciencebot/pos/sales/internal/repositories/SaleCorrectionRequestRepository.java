package com.sciencebot.pos.sales.internal.repositories;

import com.sciencebot.pos.sales.SaleCorrectionStatus;
import com.sciencebot.pos.sales.internal.entities.SaleCorrectionRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface SaleCorrectionRequestRepository extends JpaRepository<SaleCorrectionRequest, Long> {

    boolean existsByStoreIdAndPendingSaleId(Long storeId, Long saleId);

    /** Reads the column again: an entity already loaded would still say PENDING after another review committed. */
    @Query("SELECT r.status FROM SaleCorrectionRequest r WHERE r.id = :id AND r.storeId = :storeId")
    SaleCorrectionStatus findStatus(@Param("id") Long id, @Param("storeId") Long storeId);

    Optional<SaleCorrectionRequest> findByIdAndStoreId(Long id, Long storeId);

    Page<SaleCorrectionRequest> findByStoreIdOrderByRequestedAtDescIdDesc(Long storeId, Pageable pageable);

    Page<SaleCorrectionRequest> findByStoreIdAndStatusOrderByRequestedAtDescIdDesc(Long storeId, SaleCorrectionStatus status,
                                                                                  Pageable pageable);
}
