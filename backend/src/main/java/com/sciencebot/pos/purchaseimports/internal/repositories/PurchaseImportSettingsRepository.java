package com.sciencebot.pos.purchaseimports.internal.repositories;

import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseImportSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseImportSettingsRepository extends JpaRepository<PurchaseImportSettings, Long> {
}
