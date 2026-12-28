package com.sciencebot.pos.cashregister;

/** A session is OPEN while its user sells against it and CLOSED once the cash has been counted. */
public enum CashSessionStatus {
    OPEN,
    CLOSED
}
