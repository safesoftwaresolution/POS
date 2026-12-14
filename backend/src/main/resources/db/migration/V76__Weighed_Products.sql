-- V76__Weighed_Products.sql
-- Products sold by weight (butcher shop, produce). For such a product the stock, the minimum stock and the quantity of
-- its sale and purchase lines count whole GRAMS, and its sale and purchase prices are per KILO
-- (backend/docs/modules/products/weighed-products.md). Only new columns with defaults that keep every existing row as it
-- is: no backfill. No CHECK ... IN, so it is safe on H2.
ALTER TABLE products ADD COLUMN sold_by_weight BOOLEAN NOT NULL DEFAULT FALSE;

-- The code the store's scale prints for the product (digits only); null for products the scale does not label.
ALTER TABLE products ADD COLUMN scale_plu VARCHAR(6);
ALTER TABLE products ADD CONSTRAINT UK_products_store_scale_plu UNIQUE (store_id, scale_plu);

-- Copy of the product's flag when the line was written: the history does not depend on the product's current flag.
ALTER TABLE sale_items ADD COLUMN sold_by_weight BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE purchase_items ADD COLUMN sold_by_weight BOOLEAN NOT NULL DEFAULT FALSE;
