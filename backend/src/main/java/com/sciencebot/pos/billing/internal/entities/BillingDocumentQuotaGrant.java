package com.sciencebot.pos.billing.internal.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Extra documents the platform granted to a quota pool for one quota year (V75). Insert only: it is the audit trail. */
@Entity
@Table(name = "billing_document_quota_grants")
public class BillingDocumentQuotaGrant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_store_id", nullable = false, updatable = false)
    private Long planStoreId;

    @Column(name = "period_start", nullable = false, updatable = false)
    private LocalDateTime periodStart;

    @Column(name = "documents", nullable = false, updatable = false)
    private int documents;

    @Column(name = "reason", nullable = false, length = 255, updatable = false)
    private String reason;

    @Column(name = "granted_by", nullable = false, length = 100, updatable = false)
    private String grantedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected BillingDocumentQuotaGrant() {}

    public static BillingDocumentQuotaGrant of(Long planStoreId, LocalDateTime periodStart, int documents,
                                               String reason, String grantedBy) {
        BillingDocumentQuotaGrant grant = new BillingDocumentQuotaGrant();
        grant.planStoreId = planStoreId;
        grant.periodStart = periodStart;
        grant.documents = documents;
        grant.reason = reason;
        grant.grantedBy = grantedBy;
        return grant;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getPlanStoreId() { return planStoreId; }
    public LocalDateTime getPeriodStart() { return periodStart; }
    public int getDocuments() { return documents; }
    public String getReason() { return reason; }
    public String getGrantedBy() { return grantedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
