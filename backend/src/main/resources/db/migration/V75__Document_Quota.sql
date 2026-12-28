-- V75__Document_Quota.sql
-- Yearly electronic-invoice quota per plan. A pool is the plan store (the business main store, or the store itself):
-- every store of a business shares the quota of the plan it inherits. The quota year starts when electronic invoicing
-- of the pool first becomes ACTIVE (period_anchor) and renews every 12 months.
-- Only new tables and a nullable column: existing rows keep working. No CHECK ... IN, so it is safe on H2.
CREATE TABLE billing_document_quota (
    plan_store_id BIGINT NOT NULL,
    period_anchor TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT PK_billing_document_quota PRIMARY KEY (plan_store_id),
    CONSTRAINT FK_billing_document_quota_store FOREIGN KEY (plan_store_id) REFERENCES stores(id)
);

-- Extra documents the platform grants to a pool for one quota year (period_start). Insert only: it is the audit trail.
CREATE TABLE billing_document_quota_grants (
    id BIGSERIAL PRIMARY KEY,
    plan_store_id BIGINT NOT NULL,
    period_start TIMESTAMP NOT NULL,
    documents INT NOT NULL,
    reason VARCHAR(255) NOT NULL,
    granted_by VARCHAR(100) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT FK_billing_document_quota_grants_store FOREIGN KEY (plan_store_id) REFERENCES stores(id),
    CONSTRAINT CK_billing_document_quota_grants_documents CHECK (documents > 0)
);
CREATE INDEX IDX_billing_document_quota_grants_period ON billing_document_quota_grants(plan_store_id, period_start);

-- When the invoice took a unit of its pool's quota (null = it has not). Only production invoices take one.
ALTER TABLE electronic_invoices ADD COLUMN quota_counted_at TIMESTAMP;
CREATE INDEX IDX_electronic_invoices_quota ON electronic_invoices(store_id, quota_counted_at);

-- Production invoices that were already issued, or are still waiting for the provider, count from when they started.
-- So does a failed one the provider already holds: its retry reconciles that document and never checks the quota again.
UPDATE electronic_invoices SET quota_counted_at = COALESCE(validated_at, created_at)
WHERE environment = 'PRODUCTION'
  AND (status IN ('VALIDATED', 'PENDING') OR (status = 'ERROR' AND provider_document_id IS NOT NULL));

-- Pools whose invoicing is already active: the activation date was not recorded, so the year starts when the earliest
-- billing configuration of the pool was created (setup starts right before activation).
INSERT INTO billing_document_quota (plan_store_id, period_anchor, created_at, updated_at)
SELECT COALESCE(b.main_store_id, s.id), MIN(c.created_at), CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM store_billing_config c
JOIN stores s ON s.id = c.store_id
LEFT JOIN businesses b ON b.id = s.business_id
WHERE c.status IN ('ACTIVE', 'SUSPENDED')
GROUP BY COALESCE(b.main_store_id, s.id);
