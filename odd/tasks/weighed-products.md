# Feature: weighed-products (P1 — backend base)
Objective: sell products by weight (butcher shop, produce) per the approved spec `backend/docs/modules/products/weighed-products.md`, phase P1.
Branch: `feat/weighed-products` (worktree `app.pos-worktrees/weighed-products`, from `develop` 02b7964). Delivery: ask-on-risk. Runner: `.\mvnw.cmd test` in `backend/`.

## Specs
Source of truth: `backend/docs/modules/products/weighed-products.md` (v0.2, approved 2026-12-14). P1 covers:
- S1 — Migration `V76`: `products.sold_by_weight` (default false), `products.scale_plu` (unique per store, nullable), `sale_items.sold_by_weight`, `purchase_items.sold_by_weight`. Additive, no backfill. Settings columns for the scale label go with P4 (assumption: added when code uses them).
- S2 — RN-PESO-001: product flag + PLU (digits, max 6, unique per store, only for weighed products); flag can't change once the product has sales, purchases or inventory movements; weighed product can't be a combo component nor have presentations.
- S3 — RN-PESO-002/003/004: weighed sale line `quantity` = grams, 1 g..100.000 g ("El peso debe estar entre 1 g y 100 kg"); `unit_price` = price per kg; `subtotal = round(pricePerKg × grams / 1000)` to whole pesos HALF_UP; single weight-pricing component in `products` exposed by its facade; same-product weighed lines summed for stock.
- S4 — RN-PESO-005: returns in grams, restock grams, refund via existing `chargedFor`.
- S5 — Decision 5: until P2, a sale with weighed lines is not invoiced electronically (stays a ticket) and the cashier is told.
- S6 — RN-PESO-006 (pulled into P1, assumption: without it a weighed purchase would be priced ×1000): purchase line of a weighed product = grams at cost per kg; subtotal rounded like S3; `purchase_price` stays per kg.
- S7 — Risks 3/4: reports/finance/businesses that multiply price or cost by units/stock must use the weight rule; global unit totals must not mix grams.
- S8 — RN-PESO-010: voice assistant refuses weighed products.
- S9 — Existing behavior for products sold by unit is unchanged (regression tests on sale, return, purchase, reports).

## Tasks
| ID | Specs | Route | Status | Commit |
|---|---|---|---|---|
| T1 | S1, S2 | inline | done | cc74115 |
| T2 | S3, S4, S5, S9 | inline | done | 362f024 |
| T3 | S6, S9 | inline | done | c18b356 |
| T4 | S7, S8, S9 | inline | done | 3a0b719, docs 26766c7 |
| T5 | all | inline + independent verifier (Risk item 1: migration) | done | verifier fixes, see L10 |

## Log
- L1 (2026-12-14, user): "Puedes revisar si el tema de manejar productos que se ven con refrencia a peso ya estan optimos en el sistema? Por ejemplo para una carniceria."
- L2 (2026-12-14, user): "Sí, apruebo" — spec approved with proposed answers to questions 2–5.
- L3 (2026-12-14, user): "Sí, arranca P1".
- L4: route — inline (units depend on the products facade, not independent); explorer delegated for the touchpoint map (Mapping trigger).
- L5 (T1): RED→GREEN on WeighedProductTest, WeighedProductFlagTest, WeightPricingTest, V76MigrationSqlTest; presentation check moved before save so a refused create leaves nothing. "Has movements" comes from new `InventoryFacade.hasMovements`; initial stock is set without a movement, so the flag change also needs stock 0.
- L6 (T2): RED observed (1350 g charged 38.475.000; billing NPE) → GREEN in WeighedSalesIntegrationTest and InvoiceServiceImplTest; PresentationSales, SaleServiceImpl, ComboSales and SaleCorrection tests still pass. S5: billing refuses before `reserve()` with `BillingNotEnabledException` "Las ventas con productos por peso todavía no se facturan electrónicamente: quedan como tiquete" (no invoice row, number or quota). Telling the cashier on screen is P3.
- L7 (T3): RED observed (flag false, no weight range, total ×1000). Weighed purchase refuses a presentation ("Un producto por peso no se compra por presentación").
- L8 (T4): report SQL fixed before its test was written (no RED observed for reports; by inspection the old SQL gave 1000× the margin). Voice `TicketRestorer` drops a weighed line with a warning; the POS must keep weighed lines out of the assistant ticket (P3). Invoice-photo import creates unit products only; a line matched to an existing weighed product is refused ("… se vende por peso: regístralo en Compras"), RED observed.
- L9 (T5): full suite on 26766c7: 2056 tests, 0 failures, 0 errors, 1 skipped. Known test-order hazard (pre-existing): `InvoiceConfirmationFlowTest` mocks `CategoryFacade`, so `CategorySeeder` seeds nothing in its context and `create-drop` wipes the shared H2 categories; tests needing "Alimentos y Abarrotes" fail if run right after it in a hand-picked `-Dtest` list. The full suite is unaffected.
- L10 (T5 verifier, sonnet, static; full suite after the fixes: 2058 tests, 0 failures, 1 skipped): S1, S3–S6 pass; three blockers, each reproduced RED before the fix: B1 profitability SQL divided unit products by 1 and widened their scale (`14175.0000000000000000000000` even on H2) → only the weighed branch divides, `ROUND(…, 2)`; B2 a unit product in a combo could become weighed → `products.WeightChangeValidator`, implemented by combos ("El producto X está en un combo: quítalo del combo antes de venderlo por peso"); B3 `POST /voice-sales/preview` offered weighed products → filtered out of `VoiceSaleResolver` and `LooseMatcher` (the agent now answers "not found" instead of the weight message; the `addProduct` guard stays as a backstop). Non-blocking, left as is: refunds prorate to cents per RN-PESO-005 (`chargedFor`); a 1 g line of a cheap product can charge $0; back-office activity prints "1350 x Carne"; `TopProductDto` lost its 3-arg form (only internal callers).
- L11 (2026-12-17, user): "Qiuero que hagas pruebas desde la creacion de los productos, hasta la venta todo. inventario todo. Y haz que sean productos de una carniceria." → `ButcherShopEndToEndTest`: one butcher shop day through the REST API with real logins (owner and cashier) on its own H2 database: products by weight with PLU, purchase in grams (idempotent), till open, three sales (two weighings of one product on one ticket), stock and weight refusals, billing 409, partial return, shrinkage (EXIT) and count adjustment (AJUSTE), void approved while the till is open, kardex in grams, flag change refused, low-stock report, till close (expected 245.475, difference 0), profitability and top products. Passed; a mutated expectation (14.175 → 14.176) failed, so the assertions bite.
