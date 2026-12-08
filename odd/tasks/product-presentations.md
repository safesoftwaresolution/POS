# Product presentations (pack and single unit)

Reference spec: `backend/docs/modules/products/presentations.md` (v0.1, draft). Rules RN-PRES-001..009 live there; this file tracks the work only.

## Specs
- S1: "se vende el paquete que vienen 20 y tambien se vende indiviudal ... son el mismo producto solo que con el tema de venta es diferente"
- S2: "Abro y vendo sueltos" (the pack is opened and sold loose: one stock in the smallest unit, no "open pack" action)
- S3: "Sí, redacta la spec" (only the spec for now: no implementation authorized yet)

## Tasks
| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| T1 | S1,S2,S3 | Draft spec `presentations.md` v0.1 | done | awaiting user review; 4 open questions inside |
| T2 | S1,S2 | P1 backend: `V58`, presentations CRUD, sale and return by presentation, reports on `units` | pending | blocked on spec approval |
| T3 | S1,S2 | P2 purchases by presentation + DIAN line | pending | blocked on open question 1 (DIAN code) |
| T4 | S1,S2 | P3 POS UI | pending | |

## Log
- L1: "Abro y vendo sueltos" (answer to: do you buy/sell by pack, by unit, or open the pack and sell the rest loose).
- L2: "Sí, redacta la spec" — spec drafted, not committed, no code written.
