# Feature: seller-product-receipt
Objective: sellers print today's receipt of the products the administrator marked, without choosing anything.
Branch: `feat/seller-product-receipt` (from `main`). Delivery: ask-on-risk.

## Specs
- S1: "necesito hacer un permiso para los venderes en donde ellos puedan imprimir la tirilla que tenemos de productos"
- S2: "que solo la puedan imprimir no seleccionar los productos a imprimir y demas que se supone que ya eso lo hace el administrador"
- S3: "Sí, solo hoy" (answer to: the seller receipt prints only today)

- S4: "aparte de generar una factura con todo, que se pueda imprimir la tirilla de cada producto que esta seleccionado"

## Tasks
| ID | Specs | Route | Status | Commit |
|---|---|---|---|---|
| T1 | S1, S2, S3 | inline | done | 9303c28b |
| T2 | S1, S2 | inline | done | bf25b004, docs eef1fec0 |
| T3 | S4 | inline | done | feat/seller-receipt-per-product |

T1: `GET /reports/tracked-products/today`, SELLER only, no parameters. T2: print button in Sales for sellers.

## Log
- L1 (2026-12-24): request = S1 + S2. Assumption stated and not objected: applies to every seller (no per-user toggle).
- L2: S3.
- L3: full backend and frontend (671) suites, lint and build pass. Independent verifier (Risk item 2): S1-S3 met, no blockers. RDD off.
- L4: S4. Seller sees the marked product names and prints one or all; frontend only.
