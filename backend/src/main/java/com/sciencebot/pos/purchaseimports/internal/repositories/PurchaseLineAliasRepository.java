package com.sciencebot.pos.purchaseimports.internal.repositories;

import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseLineAlias;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface PurchaseLineAliasRepository extends JpaRepository<PurchaseLineAlias, Long> {

    List<PurchaseLineAlias> findByStoreIdAndSupplierIdAndDescriptionKeyIn(Long storeId, Long supplierId,
            Collection<String> descriptionKeys);
}
