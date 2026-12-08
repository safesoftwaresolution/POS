-- V57__Cash_Sessions.sql
-- Cash sessions: each user who sells opens their own session (opening float), sells against it and closes it
-- by counting the cash. Only creates new tables and adds nullable columns, so existing rows stay as they are.
-- No CHECK ... IN and no partial indexes, so it is safe on H2.
CREATE TABLE cash_sessions (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(10) NOT NULL,
    -- user_id while the session is OPEN, NULL once closed: the UNIQUE below means one open session per user
    -- (NULLs never collide), on PostgreSQL and H2 alike.
    open_user_id BIGINT,
    opening_float DECIMAL(12,2) NOT NULL,
    opened_at TIMESTAMP NOT NULL,
    -- Touched by every sale / cash payment, so a concurrent close waits for it (see cashregister spec RN-CAJ-008).
    last_activity_at TIMESTAMP NOT NULL,
    closed_at TIMESTAMP,
    closed_by_user_id BIGINT,
    expected_cash DECIMAL(12,2),
    counted_cash DECIMAL(12,2),
    difference DECIMAL(12,2),
    note VARCHAR(500),
    CONSTRAINT FK_cash_sessions_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_cash_sessions_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT FK_cash_sessions_closed_by FOREIGN KEY (closed_by_user_id) REFERENCES users(id),
    CONSTRAINT UK_cash_sessions_open_user UNIQUE (open_user_id)
);
CREATE INDEX IDX_cash_sessions_store_opened ON cash_sessions(store_id, opened_at);
CREATE INDEX IDX_cash_sessions_store_user_opened ON cash_sessions(store_id, user_id, opened_at);

-- Totals sold per payment method, frozen when the session closes.
CREATE TABLE cash_session_totals (
    session_id BIGINT NOT NULL,
    payment_method VARCHAR(30) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    CONSTRAINT PK_cash_session_totals PRIMARY KEY (session_id, payment_method),
    CONSTRAINT FK_cash_session_totals_session FOREIGN KEY (session_id) REFERENCES cash_sessions(id)
);

-- Per-store requirement: every store starts without it; the SUPER_ADMIN turns it on store by store.
CREATE TABLE cash_register_settings (
    store_id BIGINT PRIMARY KEY,
    required BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_cash_register_settings_store FOREIGN KEY (store_id) REFERENCES stores(id)
);

ALTER TABLE sales ADD COLUMN cash_session_id BIGINT;
ALTER TABLE sales ADD CONSTRAINT FK_sales_cash_session FOREIGN KEY (cash_session_id) REFERENCES cash_sessions(id);
CREATE INDEX IDX_sales_cash_session ON sales(cash_session_id);

-- cash_refund: the part of the refund paid back in cash (it leaves the drawer of the session that processes it).
ALTER TABLE sale_returns ADD COLUMN cash_session_id BIGINT;
ALTER TABLE sale_returns ADD COLUMN cash_refund DECIMAL(12,2) NOT NULL DEFAULT 0;
ALTER TABLE sale_returns ADD CONSTRAINT FK_sale_returns_cash_session FOREIGN KEY (cash_session_id) REFERENCES cash_sessions(id);
CREATE INDEX IDX_sale_returns_cash_session ON sale_returns(cash_session_id);

ALTER TABLE credit_movements ADD COLUMN cash_session_id BIGINT;
ALTER TABLE credit_movements ADD CONSTRAINT FK_credit_movements_cash_session FOREIGN KEY (cash_session_id) REFERENCES cash_sessions(id);
CREATE INDEX IDX_credit_movements_cash_session ON credit_movements(cash_session_id);
