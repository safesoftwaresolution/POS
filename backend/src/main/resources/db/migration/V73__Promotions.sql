-- V73__Promotions.sql
-- Fixed-amount promotions of a store, applied to a whole ticket from the POS, and the store switch that turns them on.
-- A sale keeps the amount in its existing discount_amount: sales do not point at promotions, so deleting one is safe.
-- Only a new table and a new column with a default: existing rows keep working. No CHECK ... IN, so it is safe on H2.
CREATE TABLE promotions (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    name VARCHAR(60) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_promotions_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT UK_promotions_store_name UNIQUE (store_id, name)
);

-- Off until the store administrator turns promotions on.
ALTER TABLE settings ADD COLUMN promotions_enabled BOOLEAN NOT NULL DEFAULT FALSE;
