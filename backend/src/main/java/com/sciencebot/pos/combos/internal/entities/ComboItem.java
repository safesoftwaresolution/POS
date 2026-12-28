package com.sciencebot.pos.combos.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** One component of a combo: a product (its base unit, or one of its presentations) and how many of it. */
@Entity
@Table(name = "combo_items")
@Getter
@Setter
public class ComboItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "combo_id", nullable = false)
    private Combo combo;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** Presentation of the product; null = its base unit. */
    @Column(name = "presentation_id")
    private Long presentationId;

    @Column(nullable = false)
    private int quantity;
}
