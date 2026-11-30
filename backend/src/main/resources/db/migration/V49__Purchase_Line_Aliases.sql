-- V49__Purchase_Line_Aliases.sql
-- Compras desde fotos: el local recuerda a qué producto corresponde cada línea de la factura de un proveedor
-- y cuántas unidades trae el empaque. Solo crea una tabla nueva.
CREATE TABLE purchase_line_aliases (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    supplier_id BIGINT NOT NULL,
    description_key VARCHAR(200) NOT NULL,
    product_id BIGINT NOT NULL,
    units_per_package INT NOT NULL DEFAULT 1,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_purchase_line_aliases_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_purchase_line_aliases_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers(id),
    CONSTRAINT FK_purchase_line_aliases_product FOREIGN KEY (product_id) REFERENCES products(id) ON DELETE CASCADE,
    CONSTRAINT UK_purchase_line_aliases_line UNIQUE (store_id, supplier_id, description_key),
    CONSTRAINT CK_purchase_line_aliases_units CHECK (units_per_package >= 1)
);
