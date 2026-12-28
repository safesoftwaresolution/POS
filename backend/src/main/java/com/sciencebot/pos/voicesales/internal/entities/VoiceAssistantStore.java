package com.sciencebot.pos.voicesales.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "voice_assistant_stores")
@Getter
@Setter
public class VoiceAssistantStore {

    @Id
    @Column(name = "store_id")
    private Long storeId;

    @Column(nullable = false)
    private boolean enabled = false;
}
