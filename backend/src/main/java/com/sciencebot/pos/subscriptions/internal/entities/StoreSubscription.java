package com.sciencebot.pos.subscriptions.internal.entities;

import com.sciencebot.pos.subscriptions.SubscriptionKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Subscription of one store (the store id is the key). Only the period is stored: the effective status is
 * computed on every read. A null {@code currentPeriodEnd} is a courtesy that never expires.
 */
@Entity
@Table(name = "store_subscriptions")
@Getter
@Setter
public class StoreSubscription {

    @Id
    @Column(name = "store_id", nullable = false, updatable = false)
    private Long storeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SubscriptionKind kind;

    @Column(name = "current_period_start", nullable = false)
    private LocalDateTime currentPeriodStart;

    @Column(name = "current_period_end")
    private LocalDateTime currentPeriodEnd;

    /** Last status the daily reminder job warned about; with {@link #lastNotifiedPeriodEnd} it avoids repeats. */
    @Column(name = "last_notified_state", length = 20)
    private String lastNotifiedState;

    @Column(name = "last_notified_period_end")
    private LocalDateTime lastNotifiedPeriodEnd;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** Fallback only: services set the timestamps from their Clock. */
    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (updatedAt == null) {
            updatedAt = createdAt;
        }
    }
}
