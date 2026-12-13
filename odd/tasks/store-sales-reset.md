# Store sales reset (SUPER_ADMIN)

Branch `feat/store-sales-reset`. Commits approved by the user.

## Specs
- S1: "un boton en el superadmin que sea resetear tienda ... dejarla en 0 no eliminar productos ni nada, resetear ventas"
- S2 (approved scope): delete sales, returns, corrections, cash sessions and movements, credit movements (balances to 0),
  test invoices and notes of those sales. Keep products, combos, services, current stock, customers, suppliers,
  purchases, users, settings, plan, manual finance expenses and fixed costs.
- S3 (approved): blocked when the store has electronic documents issued to DIAN in production.
- S4 (approved): SUPER_ADMIN only, typing the store name to confirm, recorded in the audit.

## Tasks
| ID | Spec | Route | Status | Evidence |
|----|------|-------|--------|----------|
| T1 | S1 S2 | DAO reset + migrated-schema test | done | e95999f, StoreSalesResetTest |
| T2 | S3 S4 | service, endpoint, audit | done | e95999f, StoreServiceImplTest |
| T3 | S1 S4 | back-office button and confirmation | done | 5d1d1d5, ResetSalesModal.test |

## Log
- L1: "quiero hacer un boton en el superadmin que sea resetear tienda, entonces lo que va a hacer es dejarla en 0 no eliminar productos ni nada, resetear ventas"
- L2: "Sí, con ese alcance"
