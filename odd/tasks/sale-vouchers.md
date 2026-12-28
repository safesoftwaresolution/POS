# Sale vouchers (bonos)

Objective: the cashier of a store sees whether a ticket qualifies for a voucher, applies it, prints it and the sale records it.
Branch: `feat/sale-vouchers` (from `main` at 1932ab13). Delivery: ask-on-risk. Runners: `.\mvnw.cmd test` (from `backend/`), `npm test` + `npm run lint` (from `frontend/`).

## Specs
- S1: "necesito que cuando el muchacho vaya a imprimir, el software genere una notificación que diga si la venta aplica bono o no."
- S2: "Si el bono es de 5 mil, que se reste al total de la venta, se imprima la tirilla y se guarde la información, por ejemplo, venta con bono aplicado, en la base de datos."
- S3 (printed terms): "Un solo bono por transacción." / "No acumulable con otros bonos, descuentos o promociones."
- S4 (printed terms): "No válido los días 24 y 31 de diciembre de 2026." / "Vigencia hasta el 15 de enero de 2027, inclusive."
- S5: "Válido exclusivamente en la sede indicada."
- Design: a voucher is a store promotion with a minimum purchase (optional last day and blocked days), so it is per store and reuses the switch, the POS buttons and the server-side amount. The notice is shown on the ticket, before the sale is registered, because the voucher changes the total.

## Tasks
| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| T1 | S2,S3,S4,S5 | inline: V83, voucher rules, sale record, corrections guard | done | 5e88f706. RED: voucher test did not compile. GREEN: VoucherSalesIntegrationTest 9 |
| T2 | S1,S2,S3 | inline: POS notice and buttons, ticket, configuration form | done | 3092c235. RED 7/7, GREEN npm test 667, lint and build clean |
| T3 | all | inline: docs and full suites | done | backend 2131 tests, 0 failures, 2 skipped; browser: sale FACT-000001 45000 with voucher on a scratch H2 database. Printed ticket not seen (print dialog). Risk: item 1 (V83), item 3 (sale path) |

## Log
- L1: "Sí, constrúyelo así" (approves: notice at checkout, cashier applies, server validates, min purchase 10x, one per sale, not stackable, until 2027-01-15 except 2026-12-24 and 31, Puerto Gaitán only).
- 2026-12-24: the user asked for a date range ("que se p ueda poner fechas comprendidas"): added `validFrom` (V84). Dec 24 is only blocked if listed in the blocked days.
