# POS: optional product images, cash register review, cashier walk-through

High risk: 1 (migration), 3 (new API endpoint).

## Specs
- S1: "ponte en el rol o el papel como un vendedor natural ... que me digas los puntos críticos, puntos débiles"
- S2: "una opción que el administrador pueda activar para que en el punto de venta salga el recuadro de imagen o no ... Si tienes desactivado esto, pues que no se haga el cargado de imágenes. Si tiene activado esto, pues tratar de reducir al 100% pues todo el tema de rendimiento"
- S3: "revisemos unos aspectos de venta y la caja ... la caja todavía tengo la duda si está totalmente funcional con diferentes usuarios al mismo tiempo"

## Tasks
| ID | S# | Task | Status | Evidence |
|----|----|------|--------|----------|
| T1 | S3 | Concurrency test: several cashiers selling and closing at once | done | b604c4b; test failed first on the "Cliente General" race |
| T2 | S2 | Store setting (V63, `/settings/pos`), POS without image box, admin toggle | done | 99c3640, 0fe805a; browser: 0 images with it off |
| T3 | S2 | Smaller product uploads and cacheable public files | done | 0fe805a, 99c3640; no thumbnails for photos already uploaded; cache header not checked against R2 |
| T4 | S1,S3 | Cashier walk-through and findings report | done | findings below |

## Log
- L1: "necesito que hagas unas pruebas o ponte en el rol ... vendedor ... Haya una opción que el administrador pueda activar ... revisemos unos aspectos de venta y la caja".
- L2: Backend suite 1863 tests, 0 failures, 1 skipped. Frontend 458 tests, lint clean.

## Open findings (not fixed)
1. POS loads only the first 20 customers, unsorted, and preselects the first one, which may not be "Cliente General".
2. The sale retry key survives a failed attempt even if the ticket changes: the server returns the earlier sale (reproduced: second request with 3 units returned the 1-unit sale).
3. The server records its own total even if the ticket showed another one (reproduced: 5000 shown, 1000 recorded).
4. Search by name + Enter reports "Código no encontrado" and clears the search.
5. The cart is lost on reload.
6. Closing the drawer shows the expected cash before counting.
7. Missing for a cashier: discounts, split payment, hold a ticket, typed quantity, manual cash in/out.
8. On narrow cards the category badge overlaps the stock badge.

