-- V58__Product_Presentations.sql
-- Presentations of a product (pack of N, loose unit). The stock stays ONE counter in the smallest unit
-- (products.quantity_available); a presentation only says how many units a sale of it takes and its own price.
-- The base presentation (factor 1) is the product itself, so existing products and sales do not change.
-- Only a new table and nullable columns, plus a backfill of the new "units" columns (units = quantity, because every
-- line sold so far was a base unit). No CHECK ... IN and no partial indexes, so it is safe on H2.
CREATE TABLE product_presentations (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    name VARCHAR(60) NOT NULL,
    units_per_presentation INT NOT NULL,
    sale_price DECIMAL(12,2) NOT NULL,
    barcode VARCHAR(50),
    unit_measure_code VARCHAR(10),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_product_presentations_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_product_presentations_product FOREIGN KEY (product_id) REFERENCES products(id),
    -- NULLs never collide, so presentations without a barcode do not conflict with each other.
    CONSTRAINT UK_product_presentations_store_barcode UNIQUE (store_id, barcode)
);
CREATE INDEX IDX_product_presentations_product ON product_presentations (store_id, product_id);

ALTER TABLE sale_items ADD COLUMN presentation_id BIGINT;
ALTER TABLE sale_items ADD COLUMN presentation_name VARCHAR(60);
ALTER TABLE sale_items ADD COLUMN units INT;
UPDATE sale_items SET units = quantity;
ALTER TABLE sale_items ALTER COLUMN units SET NOT NULL;

ALTER TABLE sale_return_items ADD COLUMN units INT;
UPDATE sale_return_items SET units = quantity;
ALTER TABLE sale_return_items ALTER COLUMN units SET NOT NULL;
