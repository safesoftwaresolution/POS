package com.sciencebot.pos.voicesales.internal.services;

import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.voicesales.VoiceAssistantAccessDto;
import com.sciencebot.pos.voicesales.VoiceAssistantAccessFacade;
import com.sciencebot.pos.voicesales.internal.entities.VoiceAssistantStore;
import com.sciencebot.pos.voicesales.internal.repositories.VoiceAssistantStoreRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Not conditional: stores can be prepared before the server switch is turned on. */
@Service
@Transactional(readOnly = true)
class VoiceAssistantAccessService implements VoiceAssistantAccessFacade {

    private static final Logger log = LoggerFactory.getLogger(VoiceAssistantAccessService.class);

    private final VoiceAssistantStoreRepository repository;
    private final StoreFacade stores;
    private final boolean serverEnabled;

    VoiceAssistantAccessService(VoiceAssistantStoreRepository repository, StoreFacade stores,
            @Value("${voice-sales.enabled:false}") boolean voiceEnabled,
            @Value("${voice-sales.agent.enabled:false}") boolean agentEnabled) {
        this.repository = repository;
        this.stores = stores;
        this.serverEnabled = voiceEnabled && agentEnabled;
    }

    @Override
    public VoiceAssistantAccessDto get(Long storeId) {
        stores.getById(storeId);
        return new VoiceAssistantAccessDto(isEnabledFor(storeId), serverEnabled);
    }

    @Override
    @Transactional
    public VoiceAssistantAccessDto set(Long storeId, boolean enabled) {
        stores.getById(storeId);
        var store = repository.findById(storeId).orElseGet(VoiceAssistantStore::new);
        store.setStoreId(storeId);
        store.setEnabled(enabled);
        repository.save(store);
        log.info("Voice assistant {} for store {}", enabled ? "enabled" : "disabled", storeId);
        return new VoiceAssistantAccessDto(enabled, serverEnabled);
    }

    @Override
    public boolean isEnabledFor(Long storeId) {
        return repository.findById(storeId).map(VoiceAssistantStore::isEnabled).orElse(false);
    }
}
