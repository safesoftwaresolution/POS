-- V81__Product_Promotions.sql
-- Fixed promo price for a product or for one of its presentations (presentation_id NULL = the loose unit), valid from
-- starts_on to ends_on, both included. The POS lets the cashier choose it per line while it is valid.
-- A sale line keeps the promotion id, its name and the regular price it replaced, with no foreign key to the
-- promotion: deleting a promotion never touches sales already made.
-- Only new tables/columns (nullable on sale_items) and no CHECK ... IN, so existing rows keep working and it is safe on H2.
CREATE TABLE product_promotions (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    name VARCHAR(60) NOT NULL,
    product_id BIGINT NOT NULL,
    presentation_id BIGINT,
    promo_price DECIMAL(12,2) NOT NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_product_promotions_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_product_promotions_product FOREIGN KEY (product_id) REFERENCES products(id),
    CONSTRAINT FK_product_promotions_presentation FOREIGN KEY (presentation_id) REFERENCES product_presentations(id),
    CONSTRAINT UK_product_promotions_store_name UNIQUE (store_id, name),
    CONSTRAINT CK_product_promotions_period CHECK (ends_on >= starts_on)
);
CREATE INDEX IDX_product_promotions_product ON product_promotions (store_id, product_id);

ALTER TABLE sale_items ADD COLUMN product_promotion_id BIGINT;
ALTER TABLE sale_items ADD COLUMN promotion_name VARCHAR(60);
ALTER TABLE sale_items ADD COLUMN regular_unit_price DECIMAL(12,2);
