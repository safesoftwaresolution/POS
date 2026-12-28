# Offline sales queue for the POS

Spec: `backend/docs/modules/sales/offline-sales.md` (draft v0.1, not approved).

## Specs
- S1: "¿Dependeríamos demasiado del internet? ¿Las condiciones de carrera? ¿Cómo estamos?" (pasted earlier conversation about a high-volume store)
- S2: "Sí, esa spec" (spec for operation without a connection)

## Tasks
| ID | S# | Route | Status | Commit/evidence |
|---|---|---|---|---|
| T1 | S1,S2 | Draft the spec | done | spec above; no code |
| T2 | S2 | User answers open questions 1-5 (DIAN contingency first) and approves | pending | question 1 blocks O5 |
| T3 | S2 | O1 `POST /sales/offline` + review tray | pending | high risk: stock, contract |
| T4 | S2 | O2 IndexedDB queue + local catalog | pending | |
| T5 | S2 | O3 static-only service worker | pending | |
| T6 | S2 | O4 cash: late sales, warning on close | pending | needs `cash-sale-adoption` |
| T7 | S2 | O5 invoicing on sync / DIAN contingency | pending | high risk: fiscal; unverified with Alegra/DIAN |

## Log
- L1: Pasted conversation (verbatim in the session): per-seller cash, admin consolidated, high volume, internet dependence, race conditions.
- L2: "Sí, esa spec". Findings: POS is online-only by design (`sw.js` does not cache), `registerSale` already takes an `Idempotency-Key`, the `FACT-` number is assigned by the server, and Sale has no cancelled state.
- L3: "Horas sin conexión" (scope answer). Spec updated: offline open/close of the cash session (RN-OFF-014/015), queue durability and backup (RN-OFF-016), local stock and clock window (RN-OFF-017), O3 before O2, DIAN question now mandatory. Token lifetimes checked: access 15 min, refresh 7 days.
- L4: "Tres o más" (devices selling at once). Spec updated: per-device offline stock quota (RN-OFF-018, `offlineQuota` in the POS catalog, `WARN` default), shortfall grouped by product, throttled sync from several devices.
- L5: "Solo avisar" — exceeding the offline quota warns and flags the sale `over_quota`; no blocking by default.
