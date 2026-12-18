-- Who took each part of a split sale and when. Existing parts were all taken with the sale itself, so they inherit its
-- seller and time; from now on the service writes both when it creates the part.
ALTER TABLE sale_payments ADD COLUMN created_at TIMESTAMP;
ALTER TABLE sale_payments ADD COLUMN created_by BIGINT;

UPDATE sale_payments SET created_at = (SELECT s.created_at FROM sales s WHERE s.id = sale_payments.sale_id);
UPDATE sale_payments SET created_by = (SELECT s.user_id FROM sales s WHERE s.id = sale_payments.sale_id);

ALTER TABLE sale_payments ALTER COLUMN created_at SET NOT NULL;
ALTER TABLE sale_payments ALTER COLUMN created_by SET NOT NULL;
