-- V84__Voucher_Start_Date.sql
-- First day a voucher is received. Nullable: existing vouchers have no start.
ALTER TABLE promotions ADD COLUMN valid_from DATE;
