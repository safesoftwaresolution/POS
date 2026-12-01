package com.sciencebot.pos.stores.internal.entities;

import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** Plan de suscripción: define cuántos usuarios adicionales (además del administrador) puede tener un local. */
@Entity
@Table(name = "plans")
@Getter
@Setter
public class PlanEntity {

    @Id
    @Column(length = 20)
    private String code;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(name = "max_additional_users", nullable = false)
    private int maxAdditionalUsers;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "monthly_price", precision = 12, scale = 2)
    private BigDecimal monthlyPrice;

    @Column(name = "yearly_price", precision = 12, scale = 2)
    private BigDecimal yearlyPrice;

    /** Documentos electrónicos incluidos por año; null = sin cupo definido. Solo catálogo: no limita la facturación. */
    @Column(name = "included_documents_per_year")
    private Integer includedDocumentsPerYear;

    /** Si el plan incluye facturación electrónica. Solo catálogo: no habilita ni bloquea la emisión. */
    // The default mirrors V51, so the Hibernate-built test schema accepts the same raw INSERTs as the migrated one.
    @ColumnDefault("false")
    @Column(name = "billing_included", nullable = false)
    private boolean billingIncluded;
}
