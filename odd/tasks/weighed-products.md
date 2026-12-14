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
| T1 | S1, S2 | inline | pending | |
| T2 | S3, S4, S5, S9 | inline | pending | |
| T3 | S6, S9 | inline | pending | |
| T4 | S7, S8, S9 | inline | pending | |
| T5 | all | inline + independent verifier (Risk item 1: migration) | pending | |

## Log
- L1 (2026-12-14, user): "Puedes revisar si el tema de manejar productos que se ven con refrencia a peso ya estan optimos en el sistema? Por ejemplo para una carniceria."
- L2 (2026-12-14, user): "Sí, apruebo" — spec approved with proposed answers to questions 2–5.
- L3 (2026-12-14, user): "Sí, arranca P1".
- L4: route — inline (units depend on the products facade, not independent); explorer delegated for the touchpoint map (Mapping trigger).
