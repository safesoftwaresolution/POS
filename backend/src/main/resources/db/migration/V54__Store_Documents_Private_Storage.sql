-- V54__Store_Documents_Private_Storage.sql
-- Los documentos KYC pasan a un bucket privado: los nuevos guardan solo la clave del objeto. La URL pública de
-- los ya subidos se conserva; la clave la completa el job de reubicación después de verificar cada copia.
ALTER TABLE store_documents ADD COLUMN document_key VARCHAR(500);
ALTER TABLE store_documents ALTER COLUMN document_url DROP NOT NULL;
-- H2 2.4.x (dev) deja de aceptar escrituras en una tabla alterada que tenga CHECK ... IN al cerrarse la
-- conexión de Flyway (también si se escribe como OR, que H2 convierte en IN). Se recrean las mismas
-- restricciones con CASE, válido en H2 y PostgreSQL. IF EXISTS: hay pruebas que las sueltan antes por ese bug.
ALTER TABLE store_documents DROP CONSTRAINT IF EXISTS CK_store_docs_status;
ALTER TABLE store_documents DROP CONSTRAINT IF EXISTS CK_store_docs_type;
ALTER TABLE store_documents ADD CONSTRAINT CK_store_docs_status
    CHECK (CASE status WHEN 'PENDING' THEN 1 WHEN 'APPROVED' THEN 1 WHEN 'REJECTED' THEN 1 ELSE 0 END = 1);
ALTER TABLE store_documents ADD CONSTRAINT CK_store_docs_type
    CHECK (CASE document_type WHEN 'RUT' THEN 1 WHEN 'COMMERCE_CHAMBER' THEN 1 WHEN 'ID_CARD' THEN 1
        WHEN 'BANK_CERTIFICATE' THEN 1 WHEN 'OTHER' THEN 1 ELSE 0 END = 1);
