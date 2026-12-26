package com.sciencebot.pos.promotions.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A fixed promo price for a product, or for one of its presentations when {@code presentationId} is set, valid from
 * {@code startsOn} to {@code endsOn} (both included). A sale line keeps a copy of what it used, not a link.
 */
@Entity
@Table(name = "product_promotions", uniqueConstraints = {
        @UniqueConstraint(name = "UK_product_promotions_store_name", columnNames = {"store_id", "name"})
})
@Getter
@Setter
public class ProductPromotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** Null = the promotion is for the product's loose unit. */
    @Column(name = "presentation_id")
    private Long presentationId;

    @Column(name = "promo_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal promoPrice;

    /** Equal units that form a group; from 2 on, {@code promoPrice} is the price of the whole group. */
    @Column(name = "required_quantity", nullable = false)
    private int requiredQuantity = 1;

    @Column(name = "starts_on", nullable = false)
    private LocalDate startsOn;

    @Column(name = "ends_on", nullable = false)
    private LocalDate endsOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    /** Valid on {@code day}: from its first day to its last, both included. */
    public boolean validOn(LocalDate day) {
        return !day.isBefore(startsOn) && !day.isAfter(endsOn);
    }
}
