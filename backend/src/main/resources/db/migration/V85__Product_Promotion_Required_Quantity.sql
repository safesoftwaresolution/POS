-- V85__Product_Promotion_Required_Quantity.sql
-- A product promotion can require N equal units. With N >= 2, promo_price is the price of the whole group.
-- Existing promotions keep N = 1. A sale line keeps the N it was sold with, so a correction cannot break a group.
ALTER TABLE product_promotions ADD COLUMN required_quantity INT NOT NULL DEFAULT 1;
ALTER TABLE sale_items ADD COLUMN promotion_quantity INT;
