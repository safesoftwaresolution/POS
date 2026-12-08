# Cash register sessions (phase 1)

Reference spec: `backend/docs/modules/cashregister/spec.md` (v1.0). Rules RN-CAJ-001..009 live there; this file tracks the work only.

## Specs
- S1: "el vendedor abre una caja y esa caja está para ese vendedor"
- S2: "Otra persona con el mismo local, pero otro vendedor, o sea, otro usuario vendedor, abra otra caja"
- S3: "el administrador sí pueda ver el consolidado total ... Cuánto ha entrado y todas las cosas"
- S4: "perdon que si vea el consolidado" (the SUPERVISOR also sees the consolidated view)
- S5: "¿Las condiciones de carrera?" (many cashiers selling at once must not lose or duplicate anything)
- S6: "Sí, pólvora primero" (requirement off by default, activated per store)
- S7: "Sí, fase 2" (manual finance movements are NOT part of this work)
- S8: "Sí, fuera" (offline mode is NOT part of this work)

## Tasks
| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| T1 | S1,S2,S5 | Migration `V57` + `V57MigrationSqlTest` | done | 5 tests green |
| T2 | S1,S2,S5 | Module `cashregister`: open / current / close / force-close, atomic guards | done | `CashRegisterServiceIntegrationTest` 14 green |
| T3 | S6 | Per-store requirement + `SUPER_ADMIN` endpoint | done | `CashRegisterAccessTest` 3 green; UI `CashRegisterModal` |
| T4 | S1,S5 | Sales, returns and credit payments linked to the session; preservation with the requirement off | done | `CashRegisterSalesIntegrationTest` 7 green (incl. sale vs close race) |
| T5 | S3,S4 | List, detail and consolidated summary (JdbcClient) | done | covered in `CashRegisterServiceIntegrationTest` |
| T6 | S1,S2,S3,S4 | Frontend: open/close cash in POS, `/cash` sessions and consolidated | done | lint 0 warnings, 398 vitest green, `npm run build` ok |
| T7 | all | Docs sync and harness registration (FEAT-039) | done | spec v1.0, `_roadmap.md`, `_project.md`, `_database-schema.md`, `CLAUDE.md` |
| T8 | all | Full backend suite | pending | first run: 1790 tests, 5 failures fixed (see L3); rerun in progress |

## Log
- L1: "no  que  sigue hacer el trabajo" (after the spec commit `a8c84fa`: implement the cash register sessions).
- L2: Design change vs spec v0.2: a sale or credit payment touches the session row with `UPDATE ... WHERE status='OPEN'` (column `last_activity_at`), so a close cannot slip between a sale reading the session and committing. `open_user_id` with UNIQUE replaces the partial index. Spec updated to match.
- L3: The first full run found two regressions caused by this work, both fixed: `sale_returns.cash_refund` had no column default in the Hibernate test schema (`@ColumnDefault("0")`), and the tenant guard `TenantScopedRepositoriesTest` required `store_id` in the three `UPDATE` queries of `CashSessionRepository`.
