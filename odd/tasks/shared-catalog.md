# Shared catalog with per-branch stock (businesses phase 2)

Spec: `backend/docs/modules/businesses/shared-catalog.md` (draft v0.1, not approved).

## Specs
- S1: "seguimos con lo del inventario separado por sucursales ... una opcion de inventario separados o juntos"
- S2: "lo de los modos que se configure desde el superadmin"

## Tasks
| ID | S# | Route | Status | Commit/evidence |
|---|---|---|---|---|
| T1 | S1,S2 | Draft the spec (copies with a common `catalog_key`, SUPER_ADMIN-only mode switch) | done | spec file above; no code |
| T2 | S1,S2 | User answers open questions 1-5 and approves the spec | pending | |
| T3 | S1,S2 | F1 `V60` + `PATCH catalog-mode` + preview | pending | high risk: existing data |
| T4 | S1,S2 | F2 propagation of product and presentation writes | pending | high risk: consistency, concurrency |
| T5 | S1 | F3 consolidated stock read + `/business` screen | pending | |
| T6 | S2 | F4 back-office selector + non-owner read-only | pending | |
| T7 | S1 | F5 stock transfers (optional) | pending | |

## Log
- L1: "seguimos con lo del inventario separado por sucursales, tendriamos que hacer lo de la fase dos de una opcion de inventario separados o juntos"
- L2: "lo de los modos que se configure desde el superadmin" — `businesses.catalog_mode` (V45) already exists and only `INDEPENDENT` is accepted; the spec reuses it and adds a SUPER_ADMIN `PATCH catalog-mode` with a read-only preview, like `billing-mode`.
- L3: Design choice proposed in the spec: keep one `products` row per branch (sales, atomic stock, reports and billing stay untouched) and link rows with `catalog_key`, instead of a master table plus a stock table.
- L4: Parallel draft on branch `claude/branch-statistics-access-sa9zs6` (`fase2-diseno.md`) reviewed and merged into the spec: `price_mode`, transfers with in-transit reception. Its `V58` migration number was taken; next free is `V60`.
