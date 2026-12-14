# Checkout deadlock: lock products in one order

Branch: `fix/checkout-deadlock` (base `develop`, 288d31b). Review (RDD): disabled/unmanaged.

## Specs
- S1: "bloquear los productos siempre en el mismo orden en ventas, compras y devoluciones, con su prueba de concurrencia"
- S2: "Haz esta tarea aquí: “Deadlock restante entre caja y crédito”"

## Tasks
| ID | Spec | Route | Status | Evidence |
|----|------|-------|--------|----------|
| T1 | S1 | inline: concurrency test (RED) | done | RED 4/4 deadlocks, then GREEN 5/5 |
| T2 | S1 | inline: `ProductFacade.lockStock` + callers (sale, return, purchase, void, invoice confirmation, bulk import, manual entry) | done | uncommitted |
| T3 | S1 | suite + PostgreSQL simulation | done | 2001 tests, 0 fail, 1 skipped; sim: 0 deadlocks, stock/cash/credit/invoices reconcile |
| T4 | S1 | independent verifier (high risk 4: concurrency) | done | found product/lot deadlock introduced by T2; reproduced (72 failures) and fixed |
| T5 | S2 | inline: tests for payment, void and customer swap against sales (RED) | done | 49, 146 and 120 deadlock failures on H2 |
| T6 | S2 | inline: order products, credit accounts, cash session (`CreditFacade.lockAccounts`) | done | uncommitted; 8/8 green |
| T7 | S2 | independent verifier (high risk 4) | done | cycles closed; found account creation race introduced by T6 (test red 50/50), fixed with `CustomerFacade.lock` |
| T8 | S2 | suite + PostgreSQL simulation | done | 2005 tests, 0 fail, 1 skipped; sim: 0 deadlocks, checks reconcile; payment/void/swap/first-credit-sale races all 2xx |

## Log
- L1: "Sí, corrígelo" (answer to: fix the deadlock by locking products in the same order in sales, purchases and returns, with its concurrency test).
- L2: verifier: lot rows are a second lock; product first, then its lots. Pre-existing, not reproduced, out of scope: cash session vs credit account, and two credit customer changes swapping accounts.
- L3: "Haz esta tarea aquí: “Deadlock restante entre caja y crédito”" (adds S2, the two cycles noted in L2).
