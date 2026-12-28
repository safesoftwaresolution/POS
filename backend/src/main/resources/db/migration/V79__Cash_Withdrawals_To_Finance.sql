-- A withdrawal taken from a drawer is also an expense of the store: finance_movements keeps the link to the cash movement
-- that produced it, so the same withdrawal is never counted twice. No FK on purpose: the store purge deletes both tables
-- by store and this keeps it order-free.
ALTER TABLE finance_movements ADD COLUMN cash_movement_id BIGINT;
CREATE UNIQUE INDEX UK_finance_movements_cash_movement ON finance_movements(cash_movement_id);

-- Every withdrawal already registered becomes one EXPENSE (money put in is left alone). Safe to repeat: a withdrawal that
-- already has its expense is skipped.
INSERT INTO finance_movements (store_id, type, category, description, amount, payment_method, movement_date,
                               user_id, username, created_at, updated_at, cash_movement_id)
SELECT m.store_id, 'EXPENSE', 'Salida de caja', m.reason, m.amount, 'CASH', CAST(m.created_at AS DATE),
       m.user_id, u.username, m.created_at, m.created_at, m.id
FROM cash_movements m
LEFT JOIN users u ON u.id = m.user_id
WHERE m.type = 'OUT'
  AND NOT EXISTS (SELECT 1 FROM finance_movements f WHERE f.cash_movement_id = m.id);
