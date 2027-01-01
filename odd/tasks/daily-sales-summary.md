# Daily sales summary in Ventas

Branch: `feat/daily-sales-summary` (base `main` 8bbf7ad1). Route: inline. Engram mirror: pending (server unavailable).

## Specs
- S1: "no me deja sacar un consolidado del desempeño diario. Si necesito ver lo que se hizo el 30 y 31, no me sale un total"
- S2: "Sí, que sea más visual"
- S3: "en tirilla sería más como un total [...] imprimir un consolidado y listo, pero no detallado"
- S4: "al cambiar al día siguiente, no encuentro la información"

## Tasks
| ID | Spec | What | Status |
|----|------|------|--------|
| T1 | S1 | `GET /api/v1/reports/daily-sales`, administrator only | done |
| T2 | S1 S2 S4 | Ventas: period total, per-day chart and table, "Ayer" preset | done |
| T3 | S3 | 80 mm consolidated receipt | done |
| T4 | | Module spec | done |

## Log
- L1: "Sí, impleméntalo" (approves: all in Ventas; consolidated view for the administrator only). Commits approved by L2.
- L2: "Sí, haz los commits". Backend e60e02f2, frontend a70a5188. Checks: backend 2277 tests (0 failures, 2 skipped), frontend 731, lint clean; receipt not tried on a printer.
