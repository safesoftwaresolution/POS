package com.sciencebot.pos.products.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** A product a user pinned to the top of their own POS screen. */
@Entity
@Table(name = "user_product_pins",
        uniqueConstraints = @UniqueConstraint(name = "UK_user_product_pins", columnNames = {"user_id", "product_id"}))
@Getter
@NoArgsConstructor
public class ProductPin {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public ProductPin(Long userId, Long productId) {
        this.userId = userId;
        this.productId = productId;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
