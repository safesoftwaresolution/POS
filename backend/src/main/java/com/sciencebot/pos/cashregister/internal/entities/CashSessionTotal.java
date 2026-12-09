package com.sciencebot.pos.cashregister.internal.entities;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.math.BigDecimal;

/** Total sold with one payment method, frozen when the session closes. */
@Entity
@Table(name = "cash_session_totals")
@Getter
@Setter
public class CashSessionTotal {

    @EmbeddedId
    private Key id;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Embeddable
    public record Key(
            @Column(name = "session_id", nullable = false) Long sessionId,
            @Column(name = "payment_method", nullable = false, length = 30) String paymentMethod) implements Serializable {
    }
}
