package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.purchaseimports.InvoiceReadingAccessDto;
import com.sciencebot.pos.purchaseimports.InvoiceReadingAccessFacade;
import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseImportSettings;
import com.sciencebot.pos.purchaseimports.internal.repositories.PurchaseImportSettingsRepository;
import com.sciencebot.pos.stores.StoreFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Not conditional: stores can be prepared before the server switch is turned on. */
@Service
@Transactional(readOnly = true)
class InvoiceReadingAccessService implements InvoiceReadingAccessFacade {

    private static final Logger log = LoggerFactory.getLogger(InvoiceReadingAccessService.class);

    private final PurchaseImportSettingsRepository repository;
    private final StoreFacade stores;
    private final boolean serverEnabled;

    InvoiceReadingAccessService(PurchaseImportSettingsRepository repository, StoreFacade stores,
            @Value("${purchase-imports.enabled:false}") boolean serverEnabled) {
        this.repository = repository;
        this.stores = stores;
        this.serverEnabled = serverEnabled;
    }

    @Override
    public InvoiceReadingAccessDto get(Long storeId) {
        stores.getById(storeId);
        boolean enabled = repository.findById(storeId).map(PurchaseImportSettings::isReadingEnabled).orElse(false);
        return new InvoiceReadingAccessDto(enabled, serverEnabled);
    }

    @Override
    @Transactional
    public InvoiceReadingAccessDto set(Long storeId, boolean enabled) {
        stores.getById(storeId);
        var settings = repository.findById(storeId).orElseGet(PurchaseImportSettings::new);
        settings.setStoreId(storeId);
        settings.setReadingEnabled(enabled);
        repository.save(settings);
        log.info("Invoice reading {} for store {}", enabled ? "enabled" : "disabled", storeId);
        return new InvoiceReadingAccessDto(enabled, serverEnabled);
    }
}
