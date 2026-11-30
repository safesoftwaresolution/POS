package com.sciencebot.pos.purchaseimports.internal.repositories;

import com.sciencebot.pos.purchaseimports.internal.entities.OrphanInvoiceFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrphanInvoiceFileRepository extends JpaRepository<OrphanInvoiceFile, Long> {
}
