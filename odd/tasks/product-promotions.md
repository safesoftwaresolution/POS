# Product promotions (fixed promo price per product or presentation, with validity days)

Objective: the administrator links a promotion (name, fixed price, validity days) to a product or to one of its presentations; in the POS, when that item is in the ticket and the promotion is valid, a check lets the cashier sell it at the normal price or the promo price; the sale, the receipt and the audit trail keep which promotion was used.
Branch: `main` (user works on main). Delivery: ask-on-risk. Runners: `.\mvnw.cmd test` (backend, from `backend/`), `npm test` + `npm run lint` (frontend).

## Specs
- S1: "desde el apartado de promociones, que le demos el nombre y los productos a los cuales queda ligado esa promociones" A promotion has a name and is linked to products.
- S2: "si el producto tiene presentaciones caso hipotetico, un producto tiene 4 presentaciones, y por ejemplo la promocion no se la doy al producto principal si no que a una presentacion" The link can be to the product (base unit) or to one specific presentation.
- S3: "que por ejemplo entro ese producto en el ticket entonces que se habiliten los check de abajo, si se va a vender en el precio normal o en la preventa" When the linked item is in the ticket, checks let the cashier choose normal price or the promotion.
- S4: "que se pueda configurar cuanto va a durar esa promocion osea que dias" The promotion has a configurable duration in days (valid period).
- S5: "obviamente tiene que estar toda la auditoria y en el recibo o factura que quede la constancia de que se vendio con esa promocion o no" Audit trail, and the receipt/invoice show the promotion was used (or not), like the rest of the product lines.
- S6: "Precio fijo" The promotion gives a fixed promo price (not a discount amount).
- Assumptions (not asked; change if the user says otherwise):
  - A1: only `ADMINISTRATOR` creates/edits/deletes; every selling role can choose it in the POS.
  - A2: validity = `starts_on` and `ends_on` dates (inclusive, store local date); the day count is shown as days left.
  - A3: the existing ticket-level fixed-amount promotions stay unchanged (kind `TICKET`); new ones are kind `PRODUCT`.
  - A4: the POS sends only the promotion id per line; the server checks it is valid today and that it belongs to that product/presentation, and takes the price.
  - A5: promo price per unit of the linked item (per pack for a presentation); not for weighed products or combos.
  - A6: the line keeps promotion id and name and the normal unit price; the receipt prints "Promo: X (antes $Y)".

## Tasks
| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| T1 | S1,S2,S4,A2 | inline: `V81` table `product_promotions`, entity, `ProductPromotionService` (validity days, audit `PRODUCT_PROMOTION`), facade + endpoints `/promotions/products`, store purge | done | `ProductPromotionIntegrationTest` 9 green (days, audit create/update/delete, invalid data, other store 404, POS list only valid), `PromotionStorePurgeTest`, `MigratedSchemaMatchesEntitiesTest`, `MigrationConstraintNamesTest`, `TenantScopedRepositoriesTest` green |
| T2 | S3,S5,S6,A4,A6 | inline: `CreateSaleItemCommand.productPromotionId`, server takes the price, `sale_items` keeps promotion id/name/regular price, item name tagged, idempotency compares it, refused on service/combo/weighed | done | same integration test: promo price, copy kept after deleting the promotion, presentation vs loose mismatch refused, expired/future/switch off refused, stock untouched; `SaleServiceImplTest` 28, `PresentationSalesIntegrationTest` 8, `PromotionControllerSecurityTest` 3 green |
| T3 | S3 | inline: POS per-line check normal price / promotion, derived cart drops ended promotions, payload sends only the id | done | `productPromotions.test.js`, `CartPanel.test.jsx` (3 new) green |
| T4 | S1,S2,S4 | inline: `ProductPromotionsPanel` (name, product, presentation, price, start day, days) inside Promociones | done | `productPromotions.test.js` form rules green; lint 0 warnings; build ok |
| T5 | S5 | inline: receipt prints `Promo: X (normal $Y)`, `SaleItemDto` exposes the copy, docs | done | `printTicket.test.js` green; specs promotions/sales, roadmap, schema, CLAUDE.md (next free V82) |
| T6 | all | inline: full suites | partial | frontend 100 files / 656 tests green, lint 0, build ok; full backend suite running (see Log) |

## Log
- L1 (2026-12-20): "otra cosa con el tema de promociones, vamos a modificar unas cositas, recuerdas que tenemos lo del check y todo, bueno mira lo que vamos a hacer desde el apartado de promociones, que le demos el nombre y los productos a los cuales queda ligado esa promociones, y por ejemplo mira como lo vamos a manejar si el producto tiene presentaciones caso hipotetico, un producto tiene 4 presentaciones, y por ejemplo la promocion no se la doy al producto principal si no que a una presentacion me entiendes, obviamente tiene que estar toda la auditoria y en el recibo o factura que quede la constancia de que se vendio con esa promocion o no, me entiendes lo mismo que con las facturas de los productos que tenemos,"
- L2: "osea como funcionaria, que por ejemplo entro ese producto en el ticket entonces que se habiliten los check de abajo, si se va a vender en el precio normal o en la preventa me entiendes, y que se pueda configurar cuanto va a durar esa promocion osea que dias"
- L3: Asked fixed price vs discount amount. User: "Precio fijo".
- L4: Design decisions: separate table from ticket promotions (A3); the line name carries `(Promo)` only when it fits 150 characters so the DIAN invoice line shows it; the voice assistant sells at the normal price; cashier default is the normal price.
