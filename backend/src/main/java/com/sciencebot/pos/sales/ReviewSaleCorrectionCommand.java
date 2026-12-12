package com.sciencebot.pos.sales;

import jakarta.validation.constraints.Size;

/** The administrator may replace the requested value before approving; the note explains a decision. */
public record ReviewSaleCorrectionCommand(
        @Size(max = 30) String paymentMethod,
        Long customerId,
        @Size(max = 500) String note) {
}
