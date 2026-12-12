package com.sciencebot.pos.sales.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/**
 * A product moved by a combo line: a copy taken when selling, so returns give back exactly those units and the
 * reports count them, even if the combo is edited afterwards.
 */
@Entity
@Table(name = "sale_item_components")
@Getter
@Setter
public class SaleItemComponent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_item_id", nullable = false)
    private SaleItem saleItem;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    /** Presentation the combo used; null = the base unit. */
    @Column(name = "presentation_id")
    private Long presentationId;

    /** Loose units of the product the whole line moved (line quantity × units per combo). */
    @Column(nullable = false)
    private int units;
}
