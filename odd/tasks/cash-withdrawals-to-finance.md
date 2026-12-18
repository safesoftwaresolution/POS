# Cash withdrawals as finance expenses

## Specs
- S1: "las salidas de efectivo o sacar plata en caja, se puede llegar a sumar como un egreso en finanzas"
- S2: "si ya se han registrado gastos entonces como podemos ya guardar o poner esos gastos en finanzas"
- S3: "Migrar existentes" (existing cash withdrawals are moved into finance)
- S4 (derived, from the agreed option 1): a new withdrawal creates a linked finance EXPENSE in the same transaction, never twice.

## Tasks
| ID | S# | Route | Status | Evidence |
|----|----|-------|--------|----------|
| T1 | S4 | RED tests: withdrawal creates one linked EXPENSE; IN creates none; linked rows cannot be edited/deleted in finance | done | tests green |
| T2 | S1,S4 | `cash_movement_id` on `finance_movements`; `FinanceFacade.recordCashWithdrawal`; `CashRegisterServiceImpl.addMovement` calls it | done | tests green |
| T3 | S2,S3 | `V79__Cash_Withdrawals_To_Finance.sql`: backfill every OUT, idempotent, unique link; H2 migration test | done | tests green |
| T4 | S1 | Frontend: optional category when withdrawing; linked rows read-only in finance | done | tests green |
| T5 | all | Docs, full backend + frontend suites | done | tests green |

## Log
- L1: "Migrar existentes" (answer to: migrate existing cash withdrawals or only new ones).
- L2: Decisions: only OUT counts (IN is float/change, not income); default category "Salida de caja"; linked rows are read-only in finance (cash is the source).
- L3: Found `StoreSalesResetTest` (arrived with the secundario merge) inserted `sale_payments` without V78's NOT NULL columns; fixed (it was red on `main` already).
- Not verified: PostgreSQL (V79 ran only on H2), the modal in the browser.
