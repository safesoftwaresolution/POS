-- V56__Store_Brochures.sql
-- Brochure / catalog files of a store (PDF or images in R2) and the random code of its public page.
-- Only creates new tables.
CREATE TABLE store_brochure_links (
    store_id BIGINT PRIMARY KEY,
    public_code VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_store_brochure_links_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT UK_store_brochure_links_code UNIQUE (public_code)
);

CREATE TABLE store_brochure_files (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    file_key VARCHAR(255) NOT NULL,
    file_url VARCHAR(500) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    position INT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_store_brochure_files_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT UK_store_brochure_files_key UNIQUE (file_key)
);

CREATE INDEX IDX_store_brochure_files_store ON store_brochure_files(store_id, position);
