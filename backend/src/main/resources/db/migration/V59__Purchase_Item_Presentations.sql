-- V59__Purchase_Item_Presentations.sql
-- A purchase line can be bought by presentation (e.g. 3 x "Paquete x20"): quantity stays what the supplier invoices
-- (packs) and units is what enters the single stock counter (60). Old lines were base units, so units = quantity.
-- Only nullable columns plus a backfill; no CHECK ... IN and no partial indexes, so it is safe on H2.
ALTER TABLE purchase_items ADD COLUMN presentation_id BIGINT;
ALTER TABLE purchase_items ADD COLUMN presentation_name VARCHAR(60);
ALTER TABLE purchase_items ADD COLUMN units INT;
UPDATE purchase_items SET units = quantity;
ALTER TABLE purchase_items ALTER COLUMN units SET NOT NULL;
