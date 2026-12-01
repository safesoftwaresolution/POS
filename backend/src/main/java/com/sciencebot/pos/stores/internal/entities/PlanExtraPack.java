package com.sciencebot.pos.stores.internal.entities;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/** Paquete adicional de documentos que ofrece un plan (solo catálogo). Único por (plan, documentos). */
@Entity
@Table(name = "plan_extra_packs",
        uniqueConstraints = @UniqueConstraint(name = "UQ_plan_extra_packs_plan_documents", columnNames = {"plan_code", "documents"}))
@Getter
@Setter
public class PlanExtraPack {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_code", nullable = false, length = 20)
    private String planCode;

    @Column(nullable = false)
    private int documents;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;
}
