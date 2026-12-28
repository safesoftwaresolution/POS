package com.sciencebot.pos.sales;

/** Lets another module veto the correction of a sale it has documents for, without sales calling that module. */
public interface SaleCorrectionGuard {

    /** Throws {@link IllegalArgumentException} when the sale must not change. */
    void assertCorrectable(Long storeId, Long saleId);
}
