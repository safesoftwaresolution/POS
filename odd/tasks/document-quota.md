# Document quota per plan

Objective: block electronic invoice emission once a store's yearly plan quota is used up. Branch `feat/document-quota` (from `origin/main`), delivery `ask-on-risk`.
Test runner: backend `.\mvnw.cmd test` (JUnit 5 + Spring Boot test, H2); frontend `npm test` (Vitest) and `npm run lint`.

## Specs

- **S1 Hard limit.** User: "La idea es que cuando se acebe el limite de documentos dependiendo del plan, no pueda emitir facturar electronica,". When the quota is used up, no new electronic invoice is sent to the provider.
- **S2 Allowance.** Quota = `includedDocumentsPerYear` of the plan of the pool's plan store, plus the extra documents the SUPER_ADMIN granted for the current quota year. Assumption (proposed defaults, accepted with "Implementa el límite de documentos por plan"): `billingIncluded=false` means 0; `billingIncluded=true` with `includedDocumentsPerYear=null` means unlimited.
- **S3 Period.** User chose "Año desde la activación (Recommended)": the quota year starts when the store's electronic invoicing first becomes ACTIVE and renews every 12 months, whether the plan is paid monthly or yearly.
- **S4 What counts.** Assumption (proposed defaults): only electronic invoices (document `01`) count, not credit or debit notes; only the PRODUCTION environment; REJECTED invoices do not count. The pool is the plan store (the business main store, or the store itself), so branches share their plan's quota.
- **S5 Blocked invoice.** An invoice over the quota is not sent to the provider: it stays ERROR with a clear message and no automatic retry. A manual retry after more quota is granted emits it.
- **S6 POS.** The POS disables the "Factura electrónica" switch with a message when the quota is used up.
- **S7 Store view.** The ADMINISTRATOR sees used / included documents for the current quota year.
- **S8 Back office.** The SUPER_ADMIN sees each store's usage and grants extra documents for the current quota year, with a required reason (audited).

## Tasks

- T1 [S1-S5] Backend core: V75 migration, quota pool and anchor, count and check in `InvoiceEmissionTransactions.reserve`. Route: inline. Status: done (DocumentQuotaEmissionTest 10/10, V75MigrationSqlTest 1/1, ElectronicInvoiceEmissionTest green).
- T2 [S6-S8] Backend endpoints: quota in the activation summary, store usage, back-office usage and grants. Route: inline. Status: done (DocumentQuotaControllerSecurityTest 6/6, BillingActivationControllerTest, StoreBillingConfigServiceImplTest green).
- T3 [S6-S8] Frontend: POS switch, store usage, back-office usage and grant form. Route: inline. Status: done (documentQuota.test.js 8/8, full Vitest 600/600, build ok; lint: 1 pre-existing warning in useStockStream.js, untouched).
- T4 [S1-S8] Docs: billing spec, stores RN-STORE-010, roadmap, database schema, CLAUDE.md migration list. Route: inline. Status: done.

## Log

- L1 (2026-12-14) User request: "Implementa el límite de documentos por plan"
- L2 (2026-12-14) Period decision: "Año desde la activación (Recommended)".
- L3 Route evidence: units depend on each other (frontend on backend contract), so no parallel writers; all inline. Risk: item 4 (concurrency, quota check under a lock) and item 1 (V75 backfills existing rows), so an independent verifier runs at the end.
- L4 Next free Flyway version is V75 (`origin/main` has V73 voice assistant and V74 promotions).
- L5 Pool creation first used a REQUIRES_NEW transaction: 10 parallel emissions starved the Hikari pool (timeout "No se pudo iniciar el cupo de documentos"). Fixed with `INSERT ... ON CONFLICT DO NOTHING` in the same transaction, then lock the row.
- L6 RED was not observed before the backend implementation (tests written alongside the code); every test now passes against the change.
- L7 Tests: V75MigrationSqlTest drops the CHECK constraints of the tables it fills (H2 bug with CHECK ... IN from another connection); the direct `getMine` call needs `@WithMockUser` because method security wraps the controller.
- L8 Behavior change to report: stores on plans without invoicing (BASIC, trial) can no longer emit in PRODUCTION.
- L9 Full backend suite: 2003 run, 0 failures, 0 errors, 1 skipped. Independent verifier (read-only): S1-S8 PASS, no blockers. Its note 2 (a pre-V75 PRODUCTION invoice in ERROR that the provider already holds would validate without counting) fixed in the V75 backfill, pinned in V75MigrationSqlTest (green). Note 6 checked: `listByBusiness` does not filter by status. Rollout note: stores on BASIC with invoicing active get 0 documents on deploy; grant extra documents before release if any exists.
- L10 (2026-12-14) User: "Haz los tres commits". T1-T2 in 9e79c18, T3 in ad44b38, T4 in the docs commit that holds this line.
- L11 (2026-12-14) Branches with their own tax id (`SEPARATE_TAX_ID`) keep sharing the plan store's quota. User: "Cupo compartido está bien". S4 stays as written.
