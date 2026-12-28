# Product presentations (pack and single unit)

Reference spec: `backend/docs/modules/products/presentations.md` (v0.1, draft). Rules RN-PRES-001..009 live there; this file tracks the work only.

## Specs
- S1: "se vende el paquete que vienen 20 y tambien se vende indiviudal ... son el mismo producto solo que con el tema de venta es diferente"
- S2: "Abro y vendo sueltos" (the pack is opened and sold loose: one stock in the smallest unit, no "open pack" action)
- S3: "Sí, redacta la spec" (only the spec for now: no implementation authorized yet)

## Tasks
| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| T1 | S1,S2,S3 | Draft spec `presentations.md` | done | approved by the user (L3); questions 2-4 resolved with the proposals, question 1 (DIAN code) open for P2 |
| T2 | S1,S2 | P1 backend: `V58`, presentations CRUD, sale and return by presentation, reports on `units` | done | `V58MigrationSqlTest` 2, `PresentationServiceTest` 6, `PresentationSalesIntegrationTest` 8 (incl. concurrent packs, units report); full suite pending |
| T3 | S1,S2 | P2a purchases by presentation (V59) | done | backend + stock modal; see L6 |
| T3b | S1,S2 | P2b DIAN invoice line with the presentation | done | already carried by the sale line snapshot; 2 tests added. Own pack unit code still pending (L7) |
| T4 | S1,S2 | P3 POS UI | done | frontend: 412 tests, lint 0, build ok. Not exercised in a browser against a running backend; voice assistant lines are not presentation-aware |

## Log
- L1: "Abro y vendo sueltos" (answer to: do you buy/sell by pack, by unit, or open the pack and sell the rest loose).
- L2: "Sí, redacta la spec" — spec drafted, not committed, no code written.
- L3: "Aprobada la spec, empieza la fase 1".
- L4: `purchase_items` columns moved from `V58` to `V59` (phase 2): adding a NOT NULL `units` before the code writes it would break purchases. Found while testing: concurrent FIRST sales of a store race on creating the default customer (`UK_customers_store_identification`); pre-existing, outside this feature.
- L5: "Fase 3 (POS)". Cart line key = product + presentation; stock cap is per product in loose units; pack barcodes scan to the pack line; presentations managed in the product form. Voice assistant ticket (`agentTicket.js`) only carries product id + quantity, so a pack line would come back as loose units: left out of scope.
- L6: "Sí, sigue con la fase 2 de compras". Purchases by presentation done (`V59`, `PurchaseServiceImpl`, Mover stock modal). The DIAN line stays pending on the pack unit code. Purchase lines from invoice photos (`purchaseimports`) are still loose units.
- L7: "Sigue con la línea DIAN de la factura". Reading `BillingCanonicalMapper`/`SaleServiceImpl` showed the line already bills packs (name, quantity in packs, pack price, unit code or `94`), so no production change; added `BillingCanonicalMapperTest` cases. A pack-specific code (candidate `XPK`) cannot be validated here: it needs the Alegra sandbox.
