package com.sciencebot.pos.subscriptions.internal.entities;

import com.sciencebot.pos.subscriptions.BillingCycle;
import com.sciencebot.pos.subscriptions.PlanPaymentChannel;
import com.sciencebot.pos.subscriptions.PlanRequestStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnDefault;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A plan a store asked for; a SUPER_ADMIN approves or rejects it after confirming the payment outside the system. */
@Entity
@Table(name = "plan_requests")
@Getter
@Setter
public class PlanRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false, updatable = false)
    private Long storeId;

    @Column(name = "plan_code", nullable = false, updatable = false, length = 20)
    private String planCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", nullable = false, updatable = false, length = 10)
    private BillingCycle billingCycle;

    /** Fixed when the request is created, so a later price change does not alter what was asked. */
    @Column(nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private PlanRequestStatus status;

    /** What the store chose when it created the request; paying a SUPPORT request online later does not change it. */
    @Enumerated(EnumType.STRING)
    @ColumnDefault("'SUPPORT'")
    @Column(name = "payment_channel", nullable = false, updatable = false, length = 10)
    private PlanPaymentChannel paymentChannel = PlanPaymentChannel.SUPPORT;

    @Column(name = "requested_by", length = 100, updatable = false)
    private String requestedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "reviewed_by", length = 100)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "payment_reference", length = 200)
    private String paymentReference;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
