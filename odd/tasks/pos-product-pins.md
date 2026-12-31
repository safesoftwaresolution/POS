# Pinned products in the POS, per user

## Specs
- S1: "una funcionalidad que se pueda pinear o poner de favoritos un producto para que quede al rpincipio del punto de venta"
- S2: "Por cajero"

## Tasks
| ID | S# | Route | Status | Evidence |
|----|----|-------|--------|----------|
| T1 | S1,S2 | `V88` table `user_product_pins`; `PUT`/`DELETE /products/{id}/pin`; `pinned` on `/products/pos` for the signed-in user | done | `ProductPinTest`, `V88MigrationSqlTest` |
| T2 | S1 | POS: pin button on product cards, pinned entries first | done | `posCatalog`, `ProductCatalog`, `POSBento.sales` tests: RED then green |
| T3 | all | Docs and verification | done | backend 2269 tests (0 failures, 2 skipped), frontend 723 tests, lint clean |

## Log
- L1: "ey mira necesito una funcionalidad que se pueda pinear o poner de favoritos un producto para que quede al rpincipio del punto de venta"
- L2: "Por cajero" (answer to: per store or per cashier). Every POS role pins its own list. Products only (not services or combos).
