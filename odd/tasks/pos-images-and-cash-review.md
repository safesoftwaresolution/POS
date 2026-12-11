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
- L3: "sí, corrige los tres puntos críticos y revisa los molestos para trabajarlos también".

## Fixes after the review
| ID | Finding | Status | Evidence |
|----|---------|--------|----------|
| F1 | Wrong preselected customer, only one page of customers | done | general customer preselected, search box |
| F2 | Retry with a changed ticket returned the earlier sale | done | 86743c4, `409 SaleAlreadyRegistered` |
| F3 | Total different from the one on screen | done | 86743c4, `409 PriceChanged`, ticket reprices |
| F4 | Name + Enter, cart lost on reload, typed quantity, held tickets, badge overlap | done | frontend commit |

Checks: backend suite exit 0; frontend 467 tests, lint clean.

## Waiting for a decision
- Blind cash count (the expected cash also shows on "Mi caja" and on the POS bar).
- Discounts and split payment.

- L4: "si continua con eso y subes los cambios" (drawer cash in/out, then push).

| ID | Task | Status | Evidence |
|----|------|--------|----------|
| F5 | Cash put into or taken out of the drawer (`V64`, RN-CAJ-010); kept out of `finance` | done | backend 1870 tests (1 skipped), frontend 469, browser: 50000 - 8000 closed balanced at 42000 |
