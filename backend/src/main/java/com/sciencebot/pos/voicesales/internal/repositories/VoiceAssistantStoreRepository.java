package com.sciencebot.pos.voicesales.internal.repositories;

import com.sciencebot.pos.voicesales.internal.entities.VoiceAssistantStore;
import org.springframework.data.jpa.repository.JpaRepository;

/** Keyed by the store id itself, so every lookup is already scoped to one store. */
public interface VoiceAssistantStoreRepository extends JpaRepository<VoiceAssistantStore, Long> {
}
