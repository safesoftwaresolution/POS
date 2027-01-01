package com.sciencebot.pos.sales.internal.entities;

import com.sciencebot.pos.sales.SaleItemType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Entity
@Table(name = "sale_items")
@Getter
@Setter
public class SaleItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id", nullable = false)
    private Sale sale;

    /** Producto vendido; null si la linea es un servicio (item_type = SERVICE). */
    @Column(name = "product_id")
    private Long productId;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false, length = 10)
    private SaleItemType itemType = SaleItemType.PRODUCT;

    /** Servicio vendido; null si la linea es un producto. */
    @Column(name = "service_id")
    private Long serviceId;

    /** Copia del nombre/medida/UNSPSC facturados: cambiar o desactivar el servicio no altera la venta emitida. */
    @Column(name = "item_name", length = 150)
    private String itemName;

    @Column(name = "unit_measure_code", length = 10)
    private String unitMeasureCode;

    @Column(name = "unspsc_code", length = 50)
    private String unspscCode;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    /** Parte del descuento del tiquete que le toca; `subtotal` ya viene con él restado. */
    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    @org.hibernate.annotations.ColumnDefault("0")
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "tax_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRate = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    /** Presentación vendida (paquete...); null = unidad base. */
    @Column(name = "presentation_id")
    private Long presentationId;

    /** Copia del nombre de la presentación al vender: renombrarla después no cambia el historial. */
    @Column(name = "presentation_name", length = 60)
    private String presentationName;

    /** Unidades base que descontó esta línea (cantidad × unidades por presentación); el stock y los reportes se miden en unidades. */
    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("1")
    private int units = 1;

    /** Sold by weight (copy of the product flag): quantity and units are grams and unit_price is the price per kilo. */
    @Column(name = "sold_by_weight", nullable = false)
    @org.hibernate.annotations.ColumnDefault("false")
    private boolean soldByWeight = false;

    /** Combo vendido (item_type = COMBO); null en las demás líneas. Para un combo, `units` son combos. */
    @Column(name = "combo_id")
    private Long comboId;

    /** Product promotion this line was sold with (copy, no link: deleting the promotion leaves the sale as it was); null = regular price. */
    @Column(name = "product_promotion_id")
    private Long productPromotionId;

    /** Units per group of that promotion, only when 2 or more: the line quantity stays a multiple of it. */
    @Column(name = "promotion_quantity")
    private Integer promotionQuantity;

    /** Name of that promotion when the line was sold. */
    @Column(name = "promotion_name", length = 60)
    private String promotionName;

    /** Price per unit (or pack) the promotion replaced; unitPrice is the promo price. Null when there was no promotion. */
    @Column(name = "regular_unit_price", precision = 12, scale = 2)
    private BigDecimal regularUnitPrice;

    /** Productos que movió la línea de combo (copia al vender); vacío en las demás líneas. */
    @OneToMany(mappedBy = "saleItem", cascade = CascadeType.ALL, orphanRemoval = true)
    private java.util.List<SaleItemComponent> components = new java.util.ArrayList<>();
}
