# Sale line corrections and reopening rejected reviews

Branch: `feat/sale-line-corrections`, then moved to `develop` without the desktop work; the migration was renumbered to `V82`.
`feat/desktop-app` must renumber its own `V82` to `V83` or later before it merges.

## Specs
- S1: "otra opcion que sea la de cambiar el valor de la venta y especificar decir en esta venta se realizo la venta de tal y tal producto, o si de restar un producto de la venta"
- S2: "si rechace una revision poder mirarla y revisarala de nuevo para darle la solucion y que no quede rechazada"
- S3: "Solo con los productos" (the new total comes only from the lines, never typed)

## Design
- New correction type `ITEMS`: the request carries the full list of lines the sale should have (`V82`, `requested_items`).
- Lines already on the sale keep the price they were sold at; added lines take today's catalog price.
- The ticket discount amount is kept and spread again; it must stay below the new total.
- Stock moves only by the difference. `CREDIT` charge is reversed and charged again. `MIXED` sales are refused.
- Existing rules stay: open cash session, no returns, no electronic invoice, not voided.
- A `REJECTED` request can be approved later, unless the sale has another pending request.

## Tasks
| ID | Specs | Route | Status | Evidence |
|----|-------|-------|--------|----------|
| T1 | S2 | inline, backend | done, uncommitted | integration tests; rejected request approved in the browser |
| T2 | S1, S3 | inline, backend | done, uncommitted | backend suite 2148 run, 0 failures, 2 skipped |
| T3 | S1, S2 | inline, frontend | done, uncommitted | unit tests, lint, browser run on in-memory H2 |
| T4 | all | inline, docs and checks | done, uncommitted | sales spec and CLAUDE.md updated |

## Log
- L1: "ey mira quiero que se pueda volver a revisar cuando reportar una venta que no este dentro de factura electronica otra opcion que sea la de cambiar el valor de la venta y especificar decir en esta venta se realizo la venta de tal y tal producto, o si de restar un producto de la ventame entiendes y poder mirar si rechace una revision poder mirarla y revisarala de nuevo para darle la solucion y que no quede rechazada me entiendes"
- L2: "Solo con los productos"
