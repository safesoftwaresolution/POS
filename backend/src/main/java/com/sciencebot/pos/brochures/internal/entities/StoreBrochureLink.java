package com.sciencebot.pos.brochures.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "store_brochure_links")
@Getter
@Setter
public class StoreBrochureLink {

    @Id
    @Column(name = "store_id")
    private Long storeId;

    @Column(name = "public_code", nullable = false, length = 32, unique = true)
    private String publicCode;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
