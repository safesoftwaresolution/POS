package com.sciencebot.pos.cashregister;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CashMovementDto(Long id, CashMovementType type, BigDecimal amount, String reason, LocalDateTime createdAt) {
}
