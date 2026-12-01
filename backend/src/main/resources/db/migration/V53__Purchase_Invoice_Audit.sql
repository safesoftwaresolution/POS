-- V53__Purchase_Invoice_Audit.sql
-- Compras desde fotos: regla de costo por local y evidencia de cada compra confirmada. Solo crea tablas nuevas.
CREATE TABLE purchase_import_settings (
    store_id BIGINT PRIMARY KEY,
    cost_includes_tax BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT FK_purchase_import_settings_store FOREIGN KEY (store_id) REFERENCES stores(id)
);

CREATE TABLE purchase_invoice_audits (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    purchase_id BIGINT NOT NULL,
    confirmed_by VARCHAR(100) NOT NULL,
    confirmed_at TIMESTAMP NOT NULL,
    cost_includes_tax BOOLEAN NOT NULL,
    reading_json TEXT NOT NULL,
    confirmed_json TEXT NOT NULL,
    CONSTRAINT FK_purchase_invoice_audits_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_purchase_invoice_audits_purchase FOREIGN KEY (purchase_id) REFERENCES purchases(id),
    CONSTRAINT UK_purchase_invoice_audits_purchase UNIQUE (purchase_id)
);

CREATE TABLE purchase_invoice_photos (
    audit_id BIGINT NOT NULL,
    photo_position INT NOT NULL,
    storage_key VARCHAR(300) NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    content_type VARCHAR(30) NOT NULL,
    size_bytes INT NOT NULL,
    CONSTRAINT PK_purchase_invoice_photos PRIMARY KEY (audit_id, photo_position),
    CONSTRAINT FK_purchase_invoice_photos_audit FOREIGN KEY (audit_id) REFERENCES purchase_invoice_audits(id)
);

-- Archivos subidos por una confirmación que falló y que no se pudieron borrar: quedan aquí para limpiarlos.
CREATE TABLE purchase_invoice_orphan_files (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    storage_key VARCHAR(300) NOT NULL,
    created_at TIMESTAMP NOT NULL
);
