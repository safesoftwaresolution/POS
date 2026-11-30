package com.sciencebot.pos.purchaseimports.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** Which product, and how many units per package, a supplier's invoice line refers to in one store. */
@Entity
@Table(name = "purchase_line_aliases", uniqueConstraints = @UniqueConstraint(
        name = "UK_purchase_line_aliases_line", columnNames = {"store_id", "supplier_id", "description_key"}))
@Getter
@Setter
public class PurchaseLineAlias {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Column(name = "description_key", nullable = false, length = 200)
    private String descriptionKey;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "units_per_package", nullable = false)
    private int unitsPerPackage = 1;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void touch() {
        this.updatedAt = LocalDateTime.now();
    }
}
