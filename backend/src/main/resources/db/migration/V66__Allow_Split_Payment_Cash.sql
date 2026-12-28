-- A sale paid with two methods only receives cash for its cash part, so the V32 rule (cash_received >= total_amount)
-- rejected it. Written without IN (...): H2 2.4.x fails to validate that form from another connection.
ALTER TABLE sales DROP CONSTRAINT CK_sale_payment;
ALTER TABLE sales ADD CONSTRAINT CK_sale_payment CHECK (payment_method = 'CREDIT' OR payment_method = 'MIXED' OR cash_received >= total_amount);
