-- V73__Voice_Assistant_Per_Store.sql
-- Asistente de caja: el SUPER_ADMIN lo activa local por local. Solo crea una tabla nueva; todos empiezan apagados.
CREATE TABLE voice_assistant_stores (
    store_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT FK_voice_assistant_stores_store FOREIGN KEY (store_id) REFERENCES stores(id)
);
