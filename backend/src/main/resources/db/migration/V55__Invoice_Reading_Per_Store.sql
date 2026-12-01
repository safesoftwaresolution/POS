-- V55__Invoice_Reading_Per_Store.sql
-- La lectura de facturas la activa el SUPER_ADMIN local por local. Todos empiezan sin ella.
ALTER TABLE purchase_import_settings ADD COLUMN reading_enabled BOOLEAN NOT NULL DEFAULT FALSE;
