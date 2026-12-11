# Backoffice: create users for stores

High risk: 1 (migration), 2 (permissions), 3 (new API endpoint and fields).

## Specs
- S1: "necesito que desde el superadmin se puedan crear usuario para los locales".
- S2: document type and number on users: "los usuario se podran crean con cedulas o numeros de documentos?" -> "Sí, agrégalo". Optional, both together, not unique.

## Tasks
| ID | S# | Task | Status | Evidence |
|----|----|------|--------|----------|
| T1 | S1 | `POST /api/v1/backoffice/users` (SUPER_ADMIN only; store roles only; existing store; plan quota applies), test first; backoffice spec | done | BackofficeStoreUserApiIntegrationTest RED (405) then green; backend suite exit 0 |
| T2 | S1 | "Nuevo usuario" form in the backoffice user directory | done | NewStoreUserModal.test.jsx; vitest 454 passed; lint clean; browser check on dev: duplicate username refused with 400 |
| T3 | S2 | V62, user fields, validation, directory, with tests | done | RED (compile), then backend suite exit 0 incl. V62MigrationSqlTest |
| T4 | S2 | Document fields in both user forms and listings; docs | done | vitest 455 passed; lint clean; dev DB migrated to v62 and directory + form render |

## Log
- L2: "Sí, agrégalo" (to: add a document type and number field to users).
- L1: "necesito que desde el superadmin se puedan crear usuario para los locales".
