package com.sciencebot.pos.cashregister.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "cash_register_settings")
@Getter
@Setter
public class CashRegisterSettings {

    @Id
    @Column(name = "store_id")
    private Long storeId;

    @Column(nullable = false)
    private boolean required;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
