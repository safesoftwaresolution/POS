-- Same rule as V66. H2 rewrites "col = 'a' OR col = 'b'" into IN (...), which it cannot validate from a connection
-- other than the one that created it, so on the dev database no sale could be saved until a restart. CASE is kept as is.
ALTER TABLE sales DROP CONSTRAINT CK_sale_payment;
ALTER TABLE sales ADD CONSTRAINT CK_sale_payment CHECK (CASE WHEN payment_method = 'CREDIT' THEN TRUE WHEN payment_method = 'MIXED' THEN TRUE ELSE cash_received >= total_amount END);
