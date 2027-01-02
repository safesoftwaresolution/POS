# Back office: plans and subscriptions in one place

Branch `feat/backoffice-plans-subscriptions`. Engram mirror pending (server unavailable).

## Specs

- S1: "me gustaria tener un apartado donde este consolidado completamente que plan, fecha de terminacion y todo me entiendes pero todo junto sin tanta separacion"
- S2: one section "Planes y suscripciones", one row per store that owns a plan: plan, type, status, end date, users, pending request; ordered by end date, with filters (expiring, expired, with pending request).
- S3: change plan, set the end date and approve or reject requests from the same row.
- S4: secondary tabs "Historial de solicitudes" (includes unfinished online payments) and "Catálogo de planes".
- S5: the menu entries "Planes" and "Solicitudes de plan" are replaced by this one, and the subscription leaves "Locales".
- S6: a new SUPER_ADMIN only endpoint lists every subscription at once. No migration.

S2–S6 are the proposal the user approved ("Sí, impleméntalo").

## Tasks

| ID | Specs | Route | Status | Commit / evidence |
|----|-------|-------|--------|-------------------|
| T1 | S6 | `GET /api/v1/backoffice/subscriptions`, `storeName` in plan usage | done | 9b08e7d8; full suite 2262 tests, only failure was the tenant guard, fixed and rerun |
| T2 | S1–S4 | consolidated page | done | 125b7d8c |
| T3 | S5 | menu, routes, Locales | done | 125b7d8c; 740 frontend tests, lint and build ok |
| T4 | | docs and final checks | done | e369f029; checked in the browser on dev data, columns compacted to avoid horizontal scroll |

## Log

- L1: "Sí, impleméntalo"
