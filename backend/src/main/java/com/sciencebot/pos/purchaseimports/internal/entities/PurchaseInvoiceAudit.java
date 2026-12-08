package com.sciencebot.pos.purchaseimports.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Evidence of a confirmed invoice. The application never updates or deletes it. */
@Entity
@Table(name = "purchase_invoice_audits", uniqueConstraints = @UniqueConstraint(
        name = "UK_purchase_invoice_audits_purchase", columnNames = "purchase_id"))
@Getter
@Setter
public class PurchaseInvoiceAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false, updatable = false)
    private Long storeId;

    @Column(name = "purchase_id", nullable = false, updatable = false)
    private Long purchaseId;

    @Column(name = "confirmed_by", nullable = false, updatable = false, length = 100)
    private String confirmedBy;

    @Column(name = "confirmed_at", nullable = false, updatable = false)
    private LocalDateTime confirmedAt;

    @Column(name = "cost_includes_tax", nullable = false, updatable = false)
    private boolean costIncludesTax;

    @Column(name = "reading_json", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String readingJson;

    @Column(name = "confirmed_json", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String confirmedJson;

    @ElementCollection
    @CollectionTable(name = "purchase_invoice_photos", joinColumns = @JoinColumn(name = "audit_id"))
    @OrderColumn(name = "photo_position")
    private List<InvoiceEvidencePhoto> photos = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        this.confirmedAt = LocalDateTime.now();
    }
}
