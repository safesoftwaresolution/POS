package com.sciencebot.pos.sales.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

@Entity
@Table(name = "sale_return_items")
@Getter
@Setter
public class SaleReturnItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_return_id", nullable = false)
    private SaleReturn saleReturn;

    /** Referencia la linea exacta de la venta original que se esta devolviendo. */
    @Column(name = "sale_item_id", nullable = false)
    private Long saleItemId;

    /** Copia de sale_items.product_id al momento de la devolucion (evita un join extra). */
    @Column(name = "product_id")
    private Long productId;

    /** Copia de sale_items.service_id cuando la linea devuelta es un servicio (no repone stock). */
    @Column(name = "service_id")
    private Long serviceId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    /** Unidades base que esta devolución repone al stock (cantidad devuelta × unidades por presentación de la línea). */
    @Column(nullable = false)
    @org.hibernate.annotations.ColumnDefault("1")
    private int units = 1;
}
