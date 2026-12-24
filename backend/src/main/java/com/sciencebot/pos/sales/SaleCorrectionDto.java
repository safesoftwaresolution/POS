package com.sciencebot.pos.sales;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** A review request next to what the sale says today. */
public record SaleCorrectionDto(
        Long id,
        Long saleId,
        String invoiceNumber,
        BigDecimal saleTotal,
        SaleCorrectionType type,
        String currentPaymentMethod,
        Long currentCustomerId,
        String currentCustomerName,
        String requestedPaymentMethod,
        Long requestedCustomerId,
        String requestedCustomerName,
        String reason,
        SaleCorrectionStatus status,
        String requestedBy,
        LocalDateTime requestedAt,
        String reviewedBy,
        LocalDateTime reviewedAt,
        String reviewNote,
        List<SaleCorrectionLineDto> currentItems,
        List<SaleCorrectionLineDto> requestedItems) {
}
