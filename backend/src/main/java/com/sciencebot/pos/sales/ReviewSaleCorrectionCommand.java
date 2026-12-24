package com.sciencebot.pos.sales;

import jakarta.validation.Valid;
import java.util.List;
import jakarta.validation.constraints.Size;

/** The administrator may replace the requested value before approving; the note explains a decision. */
public record ReviewSaleCorrectionCommand(
        @Size(max = 30) String paymentMethod,
        Long customerId,
        @Size(max = 500) String note,
        @Size(max = 50) List<@Valid CreateSaleItemCommand> items) {

    public ReviewSaleCorrectionCommand(String paymentMethod, Long customerId, String note) {
        this(paymentMethod, customerId, note, null);
    }
}
