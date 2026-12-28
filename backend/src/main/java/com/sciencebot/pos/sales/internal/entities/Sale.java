package com.sciencebot.pos.sales.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "sales", uniqueConstraints = {
        @UniqueConstraint(name = "UK_sales_invoice_number", columnNames = "invoice_number"),
        @UniqueConstraint(name = "UK_sales_idempotency_key", columnNames = "idempotency_key")
})
@Getter
@Setter
public class Sale {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Local (tenant) donde se registro la venta. */
    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "invoice_number", nullable = false, length = 50)
    private String invoiceNumber;

    /** Clave de idempotencia (Idempotency-Key). Null = venta sin proteccion de reenvio. */
    @Column(name = "idempotency_key", length = 80)
    private String idempotencyKey;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    @org.hibernate.annotations.ColumnDefault("0")
    private BigDecimal discountAmount = BigDecimal.ZERO;

    /** Voucher the sale was paid with (a copy: deleting the promotion keeps it); null = none. */
    @Column(name = "voucher_name", length = 60)
    private String voucherName;

    @Column(name = "voucher_min_purchase", precision = 12, scale = 2)
    private BigDecimal voucherMinPurchase;

    @Column(name = "cash_received", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashReceived;

    @Column(name = "cash_change", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashChange;

    /** Código del valor del tema de parámetros PAYMENT_METHODS (CASH, NEQUI, CARD, TRANSFER...). */
    @Column(name = "payment_method", nullable = false, length = 30)
    private String paymentMethod = "CASH";

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** Set when the sale is voided: it is kept, but no longer counts anywhere. */
    @Column(name = "voided_at")
    private LocalDateTime voidedAt;

    @Column(name = "voided_by")
    private Long voidedBy;

    /** Cash session this sale was rung against; null when the store does not use sessions or before they existed. */
    @Column(name = "cash_session_id")
    private Long cashSessionId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SaleItem> items = new ArrayList<>();

    /** Vacía salvo en las ventas con varios medios de pago (`payment_method` = MIXED). */
    @OneToMany(mappedBy = "sale", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SalePayment> payments = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}
