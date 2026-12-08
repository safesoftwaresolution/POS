package com.sciencebot.pos.purchaseimports.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
// Each setting has a different writer: saving one must not write back a stale value of the other.
@org.hibernate.annotations.DynamicUpdate
@Table(name = "purchase_import_settings")
@Getter
@Setter
public class PurchaseImportSettings {

    @Id
    @Column(name = "store_id")
    private Long storeId;

    @Column(name = "cost_includes_tax", nullable = false)
    private boolean costIncludesTax = true;

    @Column(name = "reading_enabled", nullable = false)
    private boolean readingEnabled = false;
}
