# Product promotions by required quantity (bundles)

Objective: a product promotion can require N equal units (same product and presentation) and applies by itself in the POS, one group at a time.
Branch: `feat/promotion-bundles`. Delivery: ask-on-risk. Runners: `.\mvnw.cmd test` (from `backend/`), `npm test` + `npm run lint` (from `frontend/`).

## Specs
- S1: "que se active por la compra de 2 productos iguales" / "que solo se active si hay 2 producto iguales"
- S2: "Sí, por pares" (3 units = 1 group + 1 at normal price; 4 = 2 groups).
- Accepted design: field "required quantity"; with 2 or more the price entered is the group price; (superseded by L2) the POS applies it by itself and removes it when the quantity drops; the server computes it without trusting the screen; existing promotions keep quantity 1 and stay manual; same product and presentation only.
- Derived constraint (not asked): the group price must divide exactly into the quantity (to the cent), so unit price x quantity matches the invoice.

## Tasks
| ID | S# | Task | Route | Status | Commit / evidence |
|----|----|------|-------|--------|-------------------|
| T1 | S1,S2 | Backend: V85, entity/DTO/command, sale and correction validation | inline | done, uncommitted | 678 frontend tests, lint clean, full backend suite |
| T2 | S1,S2 | Frontend: form, automatic application, split into group and remainder lines | inline | done, uncommitted | 678 frontend tests, lint clean, full backend suite |
| T3 | S1,S2 | Docs | inline | done, uncommitted | 678 frontend tests, lint clean, full backend suite |

## Log
- L1: "oye mira con el tema de promociones lo del producto, que si lo seleccionan se activa cierto, bueno creo que todavia no hay nada creado con el tema de que sea que se active por la compra de 2 productos iguales, me entiendes que solo se active si hay 2 producto iguales me entiendes la idea" -> "Sí, por pares" -> "Sí, impleméntalo"
- L2: "pero asi como en promociones normales, que sale la opcion abajo me entiendes" -> not automatic: an option the cashier picks, shown once the quantity is reached. "Sí, debajo del producto" fixes the place.
- Not verified: POS screen in a real browser.
