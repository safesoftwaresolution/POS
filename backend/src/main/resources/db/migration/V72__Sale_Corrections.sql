-- Review requests on sales and the void mark. No CHECK so it is safe on H2.
ALTER TABLE sales ADD COLUMN voided_at TIMESTAMP;
ALTER TABLE sales ADD COLUMN voided_by BIGINT;

CREATE TABLE sale_correction_requests (
    id BIGSERIAL PRIMARY KEY,
    store_id BIGINT NOT NULL,
    sale_id BIGINT NOT NULL,
    pending_sale_id BIGINT,
    type VARCHAR(20) NOT NULL,
    requested_payment_method VARCHAR(30),
    requested_customer_id BIGINT,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL,
    requested_by BIGINT NOT NULL,
    requested_at TIMESTAMP NOT NULL,
    reviewed_by BIGINT,
    reviewed_at TIMESTAMP,
    review_note VARCHAR(500),
    CONSTRAINT FK_sale_corrections_store FOREIGN KEY (store_id) REFERENCES stores(id),
    CONSTRAINT FK_sale_corrections_sale FOREIGN KEY (sale_id) REFERENCES sales(id),
    CONSTRAINT FK_sale_corrections_requester FOREIGN KEY (requested_by) REFERENCES users(id)
);
CREATE UNIQUE INDEX UK_sale_corrections_pending_sale ON sale_correction_requests(pending_sale_id);
CREATE INDEX IDX_sale_corrections_store_status ON sale_correction_requests(store_id, status, requested_at);
