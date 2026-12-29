package com.sciencebot.pos.payments.internal.entities;

import com.sciencebot.pos.payments.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** One checkout started with the payment provider. Timestamps come from the module's injectable clock. */
@Entity
@Table(name = "payment_attempts")
@Getter
@Setter
public class PaymentAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 64, unique = true)
    private String reference;

    @Column(nullable = false, updatable = false, length = 30)
    private String purpose;

    @Column(name = "purpose_id", nullable = false, updatable = false)
    private Long purposeId;

    @Column(name = "store_id", nullable = false, updatable = false)
    private Long storeId;

    @Column(name = "amount_in_cents", nullable = false, updatable = false)
    private long amountInCents;

    @Column(nullable = false, updatable = false, length = 3)
    private String currency;

    /** SANDBOX or PRODUCTION: the environment the checkout was created in. */
    @Column(nullable = false, updatable = false, length = 10)
    private String environment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private PaymentStatus status;

    @Column(name = "provider_transaction_id", length = 64, unique = true)
    private String providerTransactionId;

    @Column(name = "payment_method_type", length = 30)
    private String paymentMethodType;

    @Column(name = "status_message", length = 255)
    private String statusMessage;

    @Column(name = "created_by", length = 100, updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "finalized_at")
    private LocalDateTime finalizedAt;
}
