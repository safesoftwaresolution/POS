package com.sciencebot.pos.purchaseimports.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "purchase_import_settings")
@Getter
@Setter
public class PurchaseImportSettings {

    @Id
    @Column(name = "store_id")
    private Long storeId;

    @Column(name = "cost_includes_tax", nullable = false)
    private boolean costIncludesTax = true;
}
