-- V70__Combos.sql
-- A combo is a fixed-price bundle of products of the store (their base unit or one of their presentations), built by
-- the administrator. It has no stock of its own: selling it moves the stock of every component.
-- Only new tables: existing data does not change. No CHECK ... IN, so it is safe on H2.
CREATE TABLE combos (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    sale_price DECIMAL(12,2) NOT NULL,
    tax_rate DECIMAL(5,2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_combos_store FOREIGN KEY (store_id) REFERENCES stores(id)
);
CREATE INDEX IDX_combos_store ON combos (store_id);

CREATE TABLE combo_items (
    id BIGSERIAL PRIMARY KEY,
    combo_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    -- NULL = the product's base unit.
    presentation_id BIGINT,
    quantity INT NOT NULL,
    CONSTRAINT FK_combo_items_combo FOREIGN KEY (combo_id) REFERENCES combos(id),
    CONSTRAINT FK_combo_items_product FOREIGN KEY (product_id) REFERENCES products(id),
    CONSTRAINT FK_combo_items_presentation FOREIGN KEY (presentation_id) REFERENCES product_presentations(id)
);
CREATE INDEX IDX_combo_items_combo ON combo_items (combo_id);
