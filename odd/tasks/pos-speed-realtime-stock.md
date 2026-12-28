# POS speed on mobile and real-time stock

## Specs
- S1: "estoy desde el teléfono y está muy trabado, o sea, es muy lento. ¿Qué está pasando con el rendimiento?"
- S2: "Yo facturo algo aquí y en los otros lados ya se debe quitar ... se actualice ese ítem, sin necesidad de refrescar toda la página"
- S3: "Recordemos las condiciones de carrera. Otra cosa, que sea muy responsivo."
- S4: "Sí, A y luego B" (A = performance, B = real-time stock push)
- Out of scope (user said "a futuro"): photo of the Nequi payment proof linked to the sale.

## Tasks
| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| A1 | S1 | Lightweight POS catalog endpoint (one request, only the fields the POS uses) + test | done | `GET /products/pos`; `PosCatalogTest` green; category names via `CategoryFacade.namesById` (no per-product count queries) |
| A2 | S1,S3 | POS uses it; memoized cards, lazy/async images, lighter CSS | done | POS and sidebar use it; lint 0 warnings, 404 vitest green, build ok |
| A3 | S1 | Response compression + gentler polling | done | `ResponseCompressionTest` green; POS polling 15 s -> 30 s |
| B1 | S2,S3 | Per-store SSE stream, events published after commit on every stock change | done | `GET /products/stock-stream`; `StockStreamTest` 5 green; real server: sale of 2 units pushed `quantityAvailable:98` to an open stream; unauthenticated = 401 |
| B2 | S2,S3 | POS applies events to single items; ticket lines flagged by existing `stockShortages` | done | `useStockStream` + `applyStockEvent`; 406 vitest green, lint 0 warnings |

## Log
- L1: "Sí, A y luego B" (after the diagnosis: full catalog refetched every 15 s with unused fields, full-size photos with no lazy loading, no gzip found, blur/transitions per card).
- L2: Diagnosis correction: `CategoryMapper.toDto` runs a product count per call, so `ProductMapper.toDto` fired count queries per product in `GET /products`. Only the new POS endpoint avoids it; the paged list (Products page) is unchanged and is a candidate follow-up.
- L3: First broadcaster read stock inside the AFTER_COMMIT callback with a new transaction: it needed a second connection per sale and broke `StockConcurrencyTest` (pool starvation). Now a single ordered worker reads and pushes after the sale's connection is released. A full-suite run launched alongside other Maven runs showed spurious failures (shared `target/`); the clean rerun passed: 1797 tests, 0 failures, 1 skipped.
- L4: Not verified: server-side timeout (30 min) closing a stream (async re-dispatch through Spring Security may log a harmless error); multi-instance deployments (registry is in memory).
