# Sale corrections (review requests)

Branch: `feature/sale-corrections` (from `develop`). Delivery: committed by area and pushed on user request.

## Specs
- S1: "en el menu de ventas necesito un submenu que diga revision"
- S2: "tendran una accion que diga revision o reportar en donde salga un select y diga que es lo que va a hacer, cambiar metodo de pago, cambiar el cliente, y eliminar"
- S3: "que entonces eso salga solo al administrador en la otra subpestaña y tengas esas acciones y pueda modificara segun como llege eso"
- S4: "Solo caja abierta"

## Tasks
| ID | Specs | Task | Status |
|----|-------|------|--------|
| T1 | S2 S3 S4 | Backend: V72, request/approve/reject, void, payment and customer change | done |
| T2 | S2 | Exclude voided sales from every read model | done |
| T3 | S1 S2 S3 | Frontend: Revisión tab and Reportar action | done |
| T4 | all | Verification and docs | done |

## Decisions
- "Eliminar" voids the sale (kept, marked, stock returned); never a hard delete (FKs, fiscal history).
- Correctable only while its cash session is open, with no returns and no electronic invoice.

## Log
- L1: "en el menu de ventas necesito un submenu que diga revision ... lo que hay que implementar"
- L2: "Solo caja abierta"
- L3: merged secundario/develop (combos) under this work; migration renumbered V70 -> V72; voiding a combo restocks its products.
- L4: "a bueno entonces has el commit y sube los cambios"
- L5: "Sí, corrige y sube" (independent review findings: approval/sale deadlock, payment method not validated, seller lost the credit account, invoice race, unmarked voided ticket).
