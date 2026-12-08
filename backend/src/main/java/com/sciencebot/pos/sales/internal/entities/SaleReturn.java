package com.sciencebot.pos.sales.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.ColumnDefault;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Devolucion de uno o varios items de una venta ya registrada. La venta original
 * ({@link Sale}) nunca se modifica: esto es un registro aparte, con su propio reverso de
 * inventario, que sirve de comprobante interno de la devolucion.
 */
@Entity
@Table(name = "sale_returns")
@Getter
@Setter
public class SaleReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sale_id", nullable = false)
    private Long saleId;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(length = 255)
    private String reason;

    @Column(name = "total_refund", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalRefund;

    /** The part of the refund paid back in cash: it leaves the drawer of the session that processed the return. */
    @ColumnDefault("0")
    @Column(name = "cash_refund", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashRefund = BigDecimal.ZERO;

    @Column(name = "cash_session_id")
    private Long cashSessionId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "saleReturn", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SaleReturnItem> items = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
