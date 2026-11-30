-- V50__Store_Subscriptions.sql
-- Suscripción por local: prueba al aprobar, vencimiento con gracia y solo lectura (el estado efectivo se calcula al leer,
-- no se guarda). El plan vigente sigue siendo stores.plan_code; aquí solo vive el período.
-- Sin CHECK ... IN (seguro en H2): kind, billing_cycle y status se validan en la aplicación.

-- Una suscripción por local (la clave es el local). current_period_end NULL = cortesía sin vencimiento.
-- last_notified_* los usa el job diario de avisos para no repetir un aviso en el mismo período.
CREATE TABLE store_subscriptions (
    store_id BIGINT PRIMARY KEY,
    kind VARCHAR(10) NOT NULL,
    current_period_start TIMESTAMP NOT NULL,
    current_period_end TIMESTAMP,
    last_notified_state VARCHAR(20),
    last_notified_period_end TIMESTAMP,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_store_subscriptions_store FOREIGN KEY (store_id) REFERENCES stores(id)
);

-- Historial de cambios; solo se inserta, nunca se actualiza ni se borra (salvo la purga del local).
CREATE TABLE subscription_events (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    detail VARCHAR(500),
    performed_by VARCHAR(100),
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_subscription_events_store FOREIGN KEY (store_id) REFERENCES stores(id)
);
CREATE INDEX IDX_subscription_events_store ON subscription_events(store_id, created_at);

-- Solicitudes de plan del local; el SUPER_ADMIN las aprueba o rechaza. El monto queda fijado al solicitar.
CREATE TABLE plan_requests (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    plan_code VARCHAR(20) NOT NULL,
    billing_cycle VARCHAR(10) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    status VARCHAR(15) NOT NULL,
    requested_by VARCHAR(100),
    created_at TIMESTAMP NOT NULL,
    reviewed_by VARCHAR(100),
    reviewed_at TIMESTAMP,
    payment_reference VARCHAR(200),
    rejection_reason VARCHAR(500),
    CONSTRAINT FK_plan_requests_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_plan_requests_plan FOREIGN KEY (plan_code) REFERENCES plans(code)
);
CREATE INDEX IDX_plan_requests_status_created ON plan_requests(status, created_at);
CREATE INDEX IDX_plan_requests_store_status ON plan_requests(store_id, status);

-- Locales que ya existen: cortesía sin vencimiento para los que operan o operaron (ACTIVE, SUSPENDED, INACTIVE).
-- PENDING_VERIFICATION y REJECTED no reciben nada: la prueba se abre cuando se aprueben.
INSERT INTO store_subscriptions (store_id, kind, current_period_start, current_period_end, created_at, updated_at)
SELECT id, 'COURTESY', CURRENT_TIMESTAMP, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM stores
WHERE status IN ('ACTIVE', 'SUSPENDED', 'INACTIVE');

INSERT INTO subscription_events (store_id, event_type, detail, performed_by, created_at)
SELECT id, 'BACKFILLED', 'Cortesia sin vencimiento al activar las suscripciones', 'system', CURRENT_TIMESTAMP
FROM stores
WHERE status IN ('ACTIVE', 'SUSPENDED', 'INACTIVE');
