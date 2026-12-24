-- V83__Sale_Vouchers.sql
-- A voucher is a promotion with a minimum purchase (optional last day and blocked days). The sale keeps the voucher
-- name and minimum: deleting the promotion leaves the sale as it was. Only nullable columns: existing rows keep working.
ALTER TABLE promotions ADD COLUMN min_purchase DECIMAL(12,2);
ALTER TABLE promotions ADD COLUMN valid_until DATE;
ALTER TABLE promotions ADD COLUMN blocked_dates VARCHAR(400);
ALTER TABLE sales ADD COLUMN voucher_name VARCHAR(60);
ALTER TABLE sales ADD COLUMN voucher_min_purchase DECIMAL(12,2);
