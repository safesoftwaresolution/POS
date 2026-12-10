# Business panel: branches as houses, "Mis inventarios", optional POS, seller on the POS

Status: T1-T5 done; independent review done, blocker fixed (`90afb58`).
Engram mirror `odd/business-panel/tasks`: pending (engram server failed to connect in this session).

## Specs

User's words, verbatim (Spanish):

- S1: "queremos que existan carros con forma de casita donde aparezcan los nombres de las sucursales. Al hacer clic, se reivindicarán las diferentes sucursales como administrador."
- S2: "quiero que mi negocio tenga un panel, o sea, algo centralizado" / "Necesitamos centralizar la información cuando el administrador tiene sucursales a su nombre."
- S3: "quiero que haya un apartado llamado “Mis inventarios” donde pueda gestionar todos los inventarios." Answer to the follow-up: "Ver y editar".
- S4: "podríamos permitirle elegir si va a usar el punto de venta o no, para evitar una carga visual innecesaria."
- S5: "Cuando un usuario tenga el rol de vendedor, el punto de venta debe ser la pantalla principal; no se mostrará el dashboard de inicio, ni las opciones de usuarios, facturación, etc."

## Baseline (explorer report, verified by reading)

- Branch switch today: dropdown `components/business/BranchSwitcher.jsx`, `POST /api/v1/auth/switch-store`, reloads the app.
- Cross-branch reads exist only in `/api/v1/business/stats/*` (`BusinessStatsDao`); no stock across branches.
- Stock edits are bound to `TenantContext` (`InventoryServiceImpl` -> `ProductFacade.adjustStock` -> `adjustStockInStore`).
- Seller lands on `/` (Dashboard) after login (`LoginBento.jsx:41`); sidebar hides only Finance, Users, Plan and Settings for sellers.
- No per-store flag to hide the POS; `StoreEntity` is where per-store config lives.

## Tasks

| ID | Spec | Route | Status | Commit / evidence |
|---|---|---|---|---|
| T1 | S5 | frontend only: landing by role, reduced sidebar and guards for SELLER | done | `utils/roleHome.test.js` red then green; lint 0; 420 tests pass; not checked live (no SELLER in the dev seed) |
| T2 | S1 | frontend only: house-shaped branch cards on `/business` (`BranchHouses`; the header dropdown stays) | done | `BranchHouses.test.jsx` (3) green; lint 0; full suite passes; not seen live (no business in the dev data) | 
| T3 | S4 | backend `stores` flag `uses_pos` (`V60`) + frontend gating | done, high risk (persisted format, consumed contract) | UI preference only, no API enforcement; sellers keep the POS. Left as is: getting-started and invoicing "ready" links to `/pos` redirect to `/` when it is off |
| T4 | S2, S3 (view) | backend owner-only read endpoint under `/api/v1/business/inventory` + frontend page `/my-inventory` | done | `70b2393` (backend) and the frontend commit; full suites pass; page not seen live (no business in the dev data) |
| T5 | S3 (edit) | owner moves stock of a branch without switching (`POST /api/v1/business/inventory/movements`) | done, high risk (security, concurrency) | `BusinessStockMovementTest` (5), full backend and 431 frontend tests pass; independent review: blocker fixed in `90afb58` (RED `UnexpectedRollbackException` with the real user service, then full backend suite green); not seen live |
| T6 | S3 (edit prices) | owner changes cost and sale price of a branch product (`PUT /api/v1/business/inventory/prices`, reuses `ProductFacade.updatePrices`) | done | `Business*Test` and 445 frontend tests pass (tests written with the code, no red run); checked in the app |

Open design question for T5: scoped `TenantContext` switch inside an owner-only endpoint (reuses the atomic `adjustStock`, no duplicated rules) versus a new store-explicit path through the facades. Proposal: the first, with a test per rule and a test that another business's store is rejected.

## Log

- L1 (verbatim request): "Ok, claro, lo que queremos es que, por ejemplo, en mi negocio necesitemos algo mucho más sencillo. Queremos que existan carros con forma de casita donde aparezcan los nombres de las sucursales. Al hacer clic, se reivindicarán las diferentes sucursales como administrador. Pero quiero que mi negocio tenga un panel, o sea, algo centralizado, porque de pronto un administrador, bueno, un dueño de una de las sucursales tendría que entrar en cada sucursal para realizar lo que antes hacía, y el panel actúa es muy pobre, es muy pobre en muchos aspectos. Entonces lo que necesitamos es que... Desde la sección de administrador, quiero que haya un apartado llamado “Mis inventarios” donde pueda gestionar todos los inventarios. Necesitamos centralizar la información cuando el administrador tiene sucursales a su nombre. Además, podríamos permitirle elegir si va a usar el punto de venta o no, para evitar una carga visual innecesaria. Cuando un usuario tenga el rol de vendedor, el punto de venta debe ser la pantalla principal; no se mostrará el dashboard de inicio, ni las opciones de usuarios, facturación, etc."
- L2: user chose "Ver y editar" for "Mis inventarios" (S3).
- L3: independent review (user: "Sí, revísalo"). Fixed: owner writes in a branch other than the home store returned 500 (movements, and by the same cause sales, purchases and returns after switching). Left open, low: `updateUsesPos` rewrites the whole store row with no `@DynamicUpdate`; a read-only store can still PATCH `/stores/me/pos`.
- L4: user, while the app check was running: "me gustaria que tambien se pueda en mis inventario poder ajustar los precios no solo el stock" (T6, extends S3).
- L5: app check on a copy of the dev DB with a business and branches (S1, S3, S5 and the `90afb58` fix): houses, stock and price changes in another branch, sale in a branch and seller landing all worked. Not covered: S4 toggle (checked earlier), purchases and returns in a branch.
- Found, pre-existing, not fixed: on H2 (the dev default) the `V1` global `UNIQUE` on `customers.identification` survives, because `V25` drops it by its PostgreSQL name, so the first sale of any second store fails with 409. The check dropped it in the scratch copy only.
