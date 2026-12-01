-- V51__Plan_Catalog.sql
-- Catalogo comercial de 4 planes (Emprendedor, Negocio, Profesional, Empresa): ademas del limite de usuarios y los
-- precios, cada plan lleva los documentos electronicos que incluye por año, si incluye facturacion y sus paquetes
-- adicionales. SOLO CATALOGO: nada de esto cuenta ni bloquea la facturacion DIAN. Sin CHECK (H2 2.4.x): los rangos se
-- validan en la aplicacion. Los codigos de plan y stores.plan_code no se tocan: nadie cambia de plan.

-- included_documents_per_year NULL = sin cupo definido o sin facturacion.
ALTER TABLE plans ADD COLUMN included_documents_per_year INT;
ALTER TABLE plans ADD COLUMN billing_included BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE plan_extra_packs (
    id BIGSERIAL PRIMARY KEY,
    plan_code VARCHAR(20) NOT NULL,
    documents INT NOT NULL,
    price DECIMAL(12,2) NOT NULL,
    CONSTRAINT FK_plan_extra_packs_plan FOREIGN KEY (plan_code) REFERENCES plans(code),
    CONSTRAINT UQ_plan_extra_packs_plan_documents UNIQUE (plan_code, documents)
);

-- Nombres comerciales (se sobrescriben; el codigo es el identificador estable).
UPDATE plans SET name = 'Emprendedor' WHERE code = 'BASIC';
UPDATE plans SET name = 'Negocio' WHERE code = 'STANDARD';
UPDATE plans SET name = 'Profesional' WHERE code = 'PRO';

-- Cuarto plan. Los otros tres conservan su max_additional_users.
INSERT INTO plans (code, name, max_additional_users, sort_order, monthly_price, yearly_price)
VALUES ('ENTERPRISE', 'Empresa', 20, 4, 129900.00, NULL);

-- Precio mensual de la imagen solo donde hoy esta sin definir: no se pisa un precio que el SUPER_ADMIN ya cargo.
-- El precio anual queda como esta (la imagen no lo trae).
UPDATE plans SET monthly_price = COALESCE(monthly_price, 39900.00) WHERE code = 'BASIC';
UPDATE plans SET monthly_price = COALESCE(monthly_price, 59900.00) WHERE code = 'STANDARD';
UPDATE plans SET monthly_price = COALESCE(monthly_price, 89900.00) WHERE code = 'PRO';

-- Emprendedor: sin facturacion ni documentos (los valores por defecto: NULL y FALSE).
UPDATE plans SET included_documents_per_year = 300, billing_included = TRUE WHERE code = 'STANDARD';
UPDATE plans SET included_documents_per_year = 1500, billing_included = TRUE WHERE code = 'PRO';
UPDATE plans SET included_documents_per_year = 5000, billing_included = TRUE WHERE code = 'ENTERPRISE';

-- Paquetes adicionales: Negocio y Profesional; Emprendedor y Empresa no ofrecen.
INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES ('STANDARD', 60, 26000.00);
INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES ('STANDARD', 140, 60000.00);
INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES ('PRO', 60, 26000.00);
INSERT INTO plan_extra_packs (plan_code, documents, price) VALUES ('PRO', 140, 60000.00);
