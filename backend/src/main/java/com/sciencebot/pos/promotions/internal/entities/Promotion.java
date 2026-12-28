package com.sciencebot.pos.promotions.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** A fixed amount off a whole ticket, offered by one store. Sales do not point at it. */
@Entity
@Table(name = "promotions", uniqueConstraints = {
        @UniqueConstraint(name = "UK_promotions_store_name", columnNames = {"store_id", "name"})
})
@Getter
@Setter
public class Promotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    /** Only vouchers: the purchase it needs. Null = plain promotion. */
    @Column(name = "min_purchase", precision = 12, scale = 2)
    private BigDecimal minPurchase;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    /** ISO dates separated by commas. */
    @Column(name = "blocked_dates", length = 400)
    private String blockedDates;

    public java.util.List<LocalDate> blockedDateList() {
        return blockedDates == null ? java.util.List.of()
                : java.util.Arrays.stream(blockedDates.split(",")).map(LocalDate::parse).toList();
    }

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
}
