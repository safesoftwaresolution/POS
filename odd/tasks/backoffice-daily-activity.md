# Back office: daily activity

Branch: `develop`. Risk: item 2 (cross-store read, must stay SUPER_ADMIN only), item 3 (new API contract). No migration.

## Specs

- S1: "desde el superadmin se pueda ver cualquier dia que elija quien vendio y quien hizo que"
- S2: "caunto vendio cada local en especifico"

Accepted design (user: "Sí, constrúyela así"): pick a date, see each store's sales and the total, open a store to
see each person, open a person to see sales, returns, cash, purchases, inventory movements, credit payments and
finance movements with their time. Read only. Product and price edits have no history and are out of scope.

## Tasks

| ID | Spec | Task | Route | Status | Evidence |
|----|------|------|-------|--------|----------|
| T1 | S1, S2 | `GET /api/v1/backoffice/activity` and per-user detail, with tests | inline | done | 90665a5; 8 tests, full backend suite |
| T2 | S1, S2 | Page `/backoffice/activity`, API client, sidebar link, tests | inline | done | 9e6936e; 502 tests, lint, build, checked in browser on a throwaway H2 |
| T3 | S1, S2 | Module spec `backend/docs/modules/backoffice/spec.md` | inline | done | docs commit |

## Log

- L1: "revisa el sistema que cambios hay nuevos que hay que subir que esta solucionado y me gustaria que desde el superadmin se pueda ver cualquier dia que elija quien vendio y quien hizo que me entiendes" + "caunto vendio cada local en especifico"
- L2: "Sí, constrúyela así"
- L3: not run against PostgreSQL (Docker daemon off).
- L4: independent review found finance movements missing (the app saves only the username). Fixed in 4c7cfea; 9 tests, full backend suite.
