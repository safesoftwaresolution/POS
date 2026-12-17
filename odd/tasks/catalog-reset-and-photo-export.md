# Delete the whole catalog and keep product photos across Excel export/import

Branch: `feat/catalog-reset-and-photo-export` (base: `develop`). No commits without explicit approval.

## Specs
- S1: "necesito una opcion de eliminar todos los productos junto con el inventario en productos, que solo tenga esa opcion el administrador de cada local"
- S2: history decision, answered by the user: "Borrar también el historial"
- S3: "cunado se exporta el excel me gustaria que se pudiera traer la foto que tiene este producto ligado para que cuando la suban a otro inventario o otra sucursal, quede con la foto"

## Tasks
| ID | Spec | Route | Status | Evidence |
|----|------|-------|--------|----------|
| T1 | S1 S2 | inline: `POST /api/v1/stores/me/reset-catalog` (ADMINISTRATOR) + Products page modal | done, uncommitted | backend 2034 tests + 2 guard tests, frontend 601 tests, lint clean; no visual check (port 3000 busy) |
| T2 | S3 | inline: `Foto (URL)` column; import copies the object into the store folder | done, uncommitted | backend 2034 tests + 2 guard tests, frontend 601 tests, lint clean; no visual check (port 3000 busy) |
| T3 | S1-S3 | tests, lint, module docs | done, uncommitted | backend 2034 tests + 2 guard tests, frontend 601 tests, lint clean; no visual check (port 3000 busy) |

Guardrails for T1 (same as the existing back-office sales reset): refused with DIAN documents in production
or with purchase invoice photo evidence; the store name must be typed; the action is audited.

## Log
- L1: verbatim request = S1 + S3. L2: user chose S2.
