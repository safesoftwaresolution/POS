package com.sciencebot.pos.billing.dto;

import java.time.LocalDateTime;

/** Extra documents the platform granted for one quota year. */
public record DocumentQuotaGrantDto(Long id, int documents, String reason, String grantedBy, LocalDateTime createdAt) {
}
