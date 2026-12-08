package com.sciencebot.pos.purchaseimports.internal.repositories;

import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseInvoiceAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PurchaseInvoiceAuditRepository extends JpaRepository<PurchaseInvoiceAudit, Long> {

    Optional<PurchaseInvoiceAudit> findByStoreIdAndPurchaseId(Long storeId, Long purchaseId);

    org.springframework.data.domain.Page<PurchaseInvoiceAudit> findByStoreIdOrderByIdDesc(Long storeId,
            org.springframework.data.domain.Pageable pageable);
}
