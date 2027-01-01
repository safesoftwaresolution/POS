-- Online payment attempts (module payments, see backend/docs/modules/payments/spec.md).
-- One row per checkout started with the payment provider (Wompi). status, purpose and environment are VARCHAR
-- without CHECK ... IN (H2 2.4.x fails validating them from another connection); the Java enums validate them.
CREATE TABLE payment_attempts (
    id                      BIGSERIAL PRIMARY KEY,
    reference               VARCHAR(64)  NOT NULL,
    purpose                 VARCHAR(30)  NOT NULL,
    purpose_id              BIGINT       NOT NULL,
    store_id                BIGINT       NOT NULL,
    amount_in_cents         BIGINT       NOT NULL,
    currency                VARCHAR(3)   NOT NULL,
    environment             VARCHAR(10)  NOT NULL,
    status                  VARCHAR(15)  NOT NULL,
    provider_transaction_id VARCHAR(64),
    payment_method_type     VARCHAR(30),
    status_message          VARCHAR(255),
    created_by              VARCHAR(100),
    created_at              TIMESTAMP    NOT NULL,
    updated_at              TIMESTAMP    NOT NULL,
    finalized_at            TIMESTAMP,

    CONSTRAINT UK_payment_attempts_reference UNIQUE (reference),
    CONSTRAINT UK_payment_attempts_provider_tx UNIQUE (provider_transaction_id),
    CONSTRAINT FK_payment_attempts_store FOREIGN KEY (store_id) REFERENCES stores(id)
);

CREATE INDEX IDX_payment_attempts_purpose ON payment_attempts(purpose, purpose_id);
CREATE INDEX IDX_payment_attempts_status_updated ON payment_attempts(status, updated_at);
