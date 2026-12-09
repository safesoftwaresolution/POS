# Adopt same-day sales without a cash session into the opened session

Spec: `backend/docs/modules/cashregister/adopcion-ventas.md` (draft v0.1, not approved).

## Specs
- S1: "si en el dia vendieron y se les olvido abrir caja, cuando abran caja le diga si pasar las facturas de ese mismo dia, a la caja con el tema del efectivo y demas"
- S2: "el apartado de caja este ligado a un vendedor ... si inicia sesion en otro dispositivo lo de la caja siga mostrando que no siga en local storage"

## Tasks
| ID | S# | Route | Status | Commit/evidence |
|---|---|---|---|---|
| T1 | S2 | Verify the cash session is server-side per user | done | `cash_sessions` (V57), one open per user (`open_user_id` UNIQUE), `GET /cash-sessions/current`; no cash state in `localStorage` |
| T2 | S1 | Draft the adoption spec | done | spec above, corrected from a parallel draft (no "annulled" state; store time zone added) |
| T3 | S1 | User answers open questions and approves | pending | |
| T4 | S1 | Implement `adopt-sales` + `cash_session_late` columns | pending | cash, concurrency |

## Log
- L1: "lo otro que quiero es con el tema de la caja, no se si ya existe una tabla de caja y todo ..." (see S1, S2)
- L2: Pasted earlier conversation: per-seller cash, admin consolidated, high volume, internet dependence, race conditions. Already covered by cashregister phase 1; offline is the gap and got its own spec (`odd/tasks/offline-sales.md`).
- L3: "Día calendario" — open question 1 resolved: orphan window is the calendar day in `cash-register.zone`.
