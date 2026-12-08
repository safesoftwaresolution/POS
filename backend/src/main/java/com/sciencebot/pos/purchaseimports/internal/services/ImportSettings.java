package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseImportSettings;
import com.sciencebot.pos.purchaseimports.internal.repositories.PurchaseImportSettingsRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cost rule of each store. A store without a saved rule keeps VAT in the cost: what it actually paid. */
@Service
@ConditionalOnProperty(name = "purchase-imports.enabled", havingValue = "true")
class ImportSettings {

    private final PurchaseImportSettingsRepository repository;

    ImportSettings(PurchaseImportSettingsRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public boolean costIncludesTax(Long storeId) {
        return repository.findById(storeId).map(PurchaseImportSettings::isCostIncludesTax).orElse(true);
    }

    @Transactional(readOnly = true)
    public boolean readingEnabled(Long storeId) {
        return repository.findById(storeId).map(PurchaseImportSettings::isReadingEnabled).orElse(false);
    }

    @Transactional
    public void save(Long storeId, boolean costIncludesTax) {
        var settings = repository.findById(storeId).orElseGet(PurchaseImportSettings::new);
        settings.setStoreId(storeId);
        settings.setCostIncludesTax(costIncludesTax);
        repository.save(settings);
    }
}
