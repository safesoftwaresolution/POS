-- V71__Combo_Sale_Lines.sql
-- A sold combo is ONE sale line (item_type = 'COMBO') with the combo's name, price and tax. sale_item_components keeps
-- the loose units each of its products moved, so returns give back exactly what was sold (even if the combo changes
-- later) and the reports can count units sold per product.
-- Existing lines do not change: the new column is NULL for all of them and the rule below keeps PRODUCT and SERVICE as
-- they were. CASE instead of OR: H2 rewrites "col = 'a' OR col = 'b'" into IN (...), which it cannot validate from a
-- connection other than the one that created it (see V68).
ALTER TABLE sale_items ADD COLUMN combo_id BIGINT;
ALTER TABLE sale_items ADD CONSTRAINT FK_sale_items_combo FOREIGN KEY (combo_id) REFERENCES combos(id);
CREATE INDEX IDX_sale_items_combo ON sale_items (combo_id);

ALTER TABLE sale_items DROP CONSTRAINT CK_sale_items_target;
ALTER TABLE sale_items ADD CONSTRAINT CK_sale_items_target CHECK (CASE
    WHEN item_type = 'PRODUCT' THEN product_id IS NOT NULL AND service_id IS NULL AND combo_id IS NULL
    WHEN item_type = 'SERVICE' THEN service_id IS NOT NULL AND product_id IS NULL AND combo_id IS NULL
    WHEN item_type = 'COMBO' THEN combo_id IS NOT NULL AND product_id IS NULL AND service_id IS NULL
    ELSE FALSE END);

CREATE TABLE sale_item_components (
    id BIGSERIAL PRIMARY KEY,
    sale_item_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    -- Presentation the combo used (NULL = the base unit); kept for the record, the stock moves in loose units.
    presentation_id BIGINT,
    -- Loose units of the product the whole line moved (line quantity x units per combo).
    units INT NOT NULL,
    CONSTRAINT FK_sale_item_components_item FOREIGN KEY (sale_item_id) REFERENCES sale_items(id),
    CONSTRAINT FK_sale_item_components_product FOREIGN KEY (product_id) REFERENCES products(id)
);
CREATE INDEX IDX_sale_item_components_item ON sale_item_components (sale_item_id);
CREATE INDEX IDX_sale_item_components_product ON sale_item_components (product_id);
