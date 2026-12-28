package com.sciencebot.pos.billing.internal.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Yearly document quota pool of a plan store (V75): the business main store, or the store itself. Its row is also
 * the lock that serializes quota checks of the pool, so two invoices never take the last document together.
 */
@Entity
@Table(name = "billing_document_quota")
public class BillingDocumentQuota {

    @Id
    @Column(name = "plan_store_id")
    private Long planStoreId;

    /** When the pool's electronic invoicing first became ACTIVE: every quota year starts on this day. */
    @Column(name = "period_anchor", nullable = false)
    private LocalDateTime periodAnchor;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected BillingDocumentQuota() {}

    public static BillingDocumentQuota anchoredAt(Long planStoreId, LocalDateTime anchor) {
        BillingDocumentQuota quota = new BillingDocumentQuota();
        quota.planStoreId = Objects.requireNonNull(planStoreId, "El local del plan es obligatorio");
        quota.periodAnchor = Objects.requireNonNull(anchor, "El inicio del cupo es obligatorio");
        return quota;
    }

    /** Start of the quota year that contains {@code now}: the anchor plus every full year elapsed since it. */
    public LocalDateTime periodStart(LocalDateTime now) {
        return periodStart(periodAnchor, now);
    }

    static LocalDateTime periodStart(LocalDateTime anchor, LocalDateTime now) {
        long years = now.isAfter(anchor) ? ChronoUnit.YEARS.between(anchor, now) : 0;
        return anchor.plusYears(years);
    }

    public Long getPlanStoreId() { return planStoreId; }
    public LocalDateTime getPeriodAnchor() { return periodAnchor; }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
