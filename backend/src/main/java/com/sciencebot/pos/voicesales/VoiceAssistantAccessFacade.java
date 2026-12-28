package com.sciencebot.pos.voicesales;

/** Which stores may use the cashier assistant. Only the platform administrator changes it, even with the server off. */
public interface VoiceAssistantAccessFacade {

    VoiceAssistantAccessDto get(Long storeId);

    VoiceAssistantAccessDto set(Long storeId, boolean enabled);

    /** Whether the platform administrator turned it on for this store. */
    boolean isEnabledFor(Long storeId);
}
