package com.sciencebot.pos.cashregister.internal.entities;

import com.sciencebot.pos.cashregister.CashSessionStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "cash_sessions", uniqueConstraints = @UniqueConstraint(name = "UK_cash_sessions_open_user", columnNames = "open_user_id"))
@Getter
@Setter
public class CashSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false, updatable = false)
    private Long storeId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CashSessionStatus status;

    /** The user id while OPEN and null once closed: its UNIQUE is the "one open session per user" rule. */
    @Column(name = "open_user_id")
    private Long openUserId;

    @Column(name = "opening_float", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal openingFloat;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private LocalDateTime openedAt;

    @Column(name = "last_activity_at", nullable = false)
    private LocalDateTime lastActivityAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "closed_by_user_id")
    private Long closedByUserId;

    @Column(name = "expected_cash", precision = 12, scale = 2)
    private BigDecimal expectedCash;

    @Column(name = "counted_cash", precision = 12, scale = 2)
    private BigDecimal countedCash;

    @Column(precision = 12, scale = 2)
    private BigDecimal difference;

    @Column(length = 500)
    private String note;
}
