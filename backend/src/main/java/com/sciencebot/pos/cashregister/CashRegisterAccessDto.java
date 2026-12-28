package com.sciencebot.pos.cashregister;

/** Whether a store must have an open cash session to sell. */
public record CashRegisterAccessDto(boolean required) {
}
