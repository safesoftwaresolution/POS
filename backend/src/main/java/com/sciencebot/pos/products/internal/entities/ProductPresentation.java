package com.sciencebot.pos.products.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "product_presentations", uniqueConstraints = {
        @UniqueConstraint(name = "UK_product_presentations_store_barcode", columnNames = {"store_id", "barcode"})
})
@Getter
@Setter
public class ProductPresentation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(name = "units_per_presentation", nullable = false)
    private int unitsPerPresentation;

    @Column(name = "sale_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal salePrice;

    @Column(length = 50)
    private String barcode;

    @Column(name = "unit_measure_code", length = 10)
    private String unitMeasureCode;

    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("true")
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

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
