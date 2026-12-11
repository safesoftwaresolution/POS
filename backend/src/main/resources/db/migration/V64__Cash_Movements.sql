-- Money put into or taken out of a drawer during a cash session, outside sales. New table only; no CHECK so it is
-- safe on H2.
CREATE TABLE cash_movements (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    session_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    type VARCHAR(10) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    reason VARCHAR(200) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_cash_movements_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_cash_movements_session FOREIGN KEY (session_id) REFERENCES cash_sessions(id),
    CONSTRAINT FK_cash_movements_user FOREIGN KEY (user_id) REFERENCES users(id)
);
CREATE INDEX IDX_cash_movements_session ON cash_movements(session_id);
