# Feature: store-brochures (public catalog/brochure page per store)
Goal: a store uploads brochure/catalog files (PDF or images), orders and deletes them from its settings, and shares one public page. Branch: feat/store-brochures (from develop). Delivery: ask-on-risk. Engram mirror: odd/store-brochures/tasks (pending, see Log).

## Specs
- S1: "pagina publica por local, mejor se trabaja asi pienso yo": each store has a public page that lists its brochure files, readable without login.
- S2: "código aleatorio": the page URL carries a random, unguessable store code (`/catalogo/<code>`); the administrator can regenerate it to cut off an old link.
- S3: "mantega la logica de guardar en r2 en una carpeta de broucher y una sub carpeta del local": files are stored in R2 under `brochure/tienda-{storeId}/`.
- S4: "en el apartado de config del local se pueda subir y tenga opciones de orden y eliminar": the store settings screen lets the ADMINISTRATOR upload, reorder and delete files.
- S5: "si se elimina pues se elimina del r2": deleting a file removes the R2 object too (after the commit; an R2 failure is only logged, with an orphan cleaner as safety net).
- S6 (assumption, user accepted): PDF or image, up to 10 files per store, 10 MB each (storage limit).

## Tasks
- [ ] T1 (S1-S6) Backend: V56, module brochures (facade, entities, service, controllers, public endpoint, security), orphan cleaner — inline
- [ ] T2 (S1-S6) Backend tests
- [ ] T3 (S1,S2,S4) Frontend: settings section + public page + route + tests
- [ ] T4 Docs: brochures spec, storage spec, _roadmap, _database-schema, CLAUDE.md module list, .ai/features.json

## Log
- L1 (2026-12-07): "sí, empieza" (go-ahead after the design summary: table store_brochures V56, public code per store regenerable, R2 `brochure/tienda-N/`, max 10 files, settings screen, public page `/catalogo/<code>`, task registered in .ai, no commits until approved). Earlier: "evalúalo como función nueva que se pueda compartir con la gente ... carpeta de broucher y una sub carpeta del local ... config del local ... orden y eliminar ... se elimina del r2"; "pagina publica por local"; "código aleatorio".
