package com.sciencebot.pos.purchases.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.ColumnDefault;
import lombok.Setter;
import java.math.BigDecimal;

@Entity
@Table(name = "purchase_items")
@Getter
@Setter
public class PurchaseItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_id", nullable = false)
    private Purchase purchase;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitCost;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "presentation_id")
    private Long presentationId;

    @Column(name = "presentation_name", length = 60)
    private String presentationName;

    /** Loose units that entered the stock: quantity x units of the presentation (equal to quantity for a base unit). */
    @Column(nullable = false)
    @ColumnDefault("1")
    private int units = 1;

    /** Bought by weight (copy of the product flag): quantity and units are grams and unit_cost is the cost per kilo. */
    @Column(name = "sold_by_weight", nullable = false)
    @ColumnDefault("false")
    private boolean soldByWeight = false;
}
