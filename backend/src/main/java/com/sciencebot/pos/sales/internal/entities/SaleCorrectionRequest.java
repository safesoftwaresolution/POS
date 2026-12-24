package com.sciencebot.pos.sales.internal.entities;

import com.sciencebot.pos.sales.SaleCorrectionStatus;
import com.sciencebot.pos.sales.SaleCorrectionType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "sale_correction_requests",
        uniqueConstraints = @UniqueConstraint(name = "UK_sale_corrections_pending_sale", columnNames = "pending_sale_id"))
@Getter
@Setter
public class SaleCorrectionRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "sale_id", nullable = false)
    private Long saleId;

    /** The sale while the request is pending, null afterwards: the unique index allows one pending request per sale. */
    @Column(name = "pending_sale_id")
    private Long pendingSaleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private SaleCorrectionType type;

    @Column(name = "requested_payment_method", length = 30)
    private String requestedPaymentMethod;

    @Column(name = "requested_customer_id")
    private Long requestedCustomerId;

    /** JSON list of {@code SaleCorrectionLineDto}: the lines asked for (type ITEMS). */
    @Column(name = "requested_items", length = 8000)
    private String requestedItems;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private SaleCorrectionStatus status = SaleCorrectionStatus.PENDING;

    @Column(name = "requested_by", nullable = false)
    private Long requestedBy;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_note", length = 500)
    private String reviewNote;
}
