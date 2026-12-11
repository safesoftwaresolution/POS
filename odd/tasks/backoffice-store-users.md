# Backoffice: create users for stores

High risk: 2 (permissions), 3 (new API endpoint).

## Specs
- S1: "necesito que desde el superadmin se puedan crear usuario para los locales".

## Tasks
| ID | S# | Task | Status | Evidence |
|----|----|------|--------|----------|
| T1 | S1 | `POST /api/v1/backoffice/users` (SUPER_ADMIN only; store roles only; existing store; plan quota applies), test first; backoffice spec | done | BackofficeStoreUserApiIntegrationTest RED (405) then green; backend suite exit 0 |
| T2 | S1 | "Nuevo usuario" form in the backoffice user directory | done | NewStoreUserModal.test.jsx; vitest 454 passed; lint clean; browser check on dev: duplicate username refused with 400 |

## Log
- L1: "necesito que desde el superadmin se puedan crear usuario para los locales".
