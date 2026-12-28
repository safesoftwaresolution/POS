# POS discounts and split payment

## Specs
- S1: "descuentos" — one discount per ticket, spread over the lines; each store sets the maximum a SELLER may give (default 0 %), ADMINISTRATOR and SUPERVISOR have no limit. (assumption)
- S2: "pago mixto" — two payment methods on one sale, credit not included. (assumption)

## Tasks
| ID | S | Task | Status | Evidence |
|----|---|------|--------|----------|
| T1 | S1 | Backend: discount, per-store limit, returns and credit note use the charged amount | done | see Log |
| T2 | S2 | Backend: sale payments, cash drawer, finance, reports, billing | done | see Log |
| T3 | S1,S2 | POS screens, ticket, returns | done | see Log |

## Log
- L1: "sigue con los descuentos y el pago mixto"

- Verification: backend 1873 tests and migration tests; frontend 473 tests, lint, build; browser on dev H2: 10 % off 12500, 6250 cash + 5000 Nequi, change 3750.
- Found in the browser: the V1/V32 `CK_sale_payment` rejected split sales (fixed in V66).
- Found: `createSaleApi` dropped `totalAmount`, so the price-changed guard of the previous batch never fired from the UI.
- Not verified: PostgreSQL, returns of split/discounted sales in the browser, Alegra with a discounted or split sale, independent review.
