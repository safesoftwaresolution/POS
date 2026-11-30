# kyc-private-documents

Goal: store KYC documents are no longer reachable through public links. Branch: `feat/kyc-private-documents` (worktree `POS-worktrees/kyc-private-storage`, from `feat/purchase-invoice-scan` @ `ddca2bc`, which includes the private storage commit `f606a3a`). Runner: `.\mvnw.cmd test` (backend), `npm test`, `npm run lint`, `npm run build` (frontend).

## Specs

From the approved plan (the user replied "Approve plan"):
- S1. KYC files go to the private bucket through the shared private storage API. No public fallback. Product images and logos do not move.
- S2. Download goes through the backend: `GET /api/v1/backoffice/stores/{storeId}/documents/{docId}/file`, `SUPER_ADMIN` only, the document must belong to that store, no caching. No owner download.
- S3. `documentUrl` leaves the API response and the back office changes in the same delivery. New files go under `documentos/tienda-{id}/`.
- S4. Existing files are copied by an opt-in job, dry run first, including files without a database row; sizes are checked and unexpected URLs reported.
- S5. Deleting the public copies is a separate explicit step after verification.
- S6. Dropping `document_url` is a later migration, not part of this branch.

Changes to the approved plan, forced or found while reading the private storage code (to be reported to the user):
- Private keys live under `private/`, so existing objects are copied to `private/documentos/...` instead of keeping their key.
- The migration does not backfill `document_key`; the copy job sets it after verifying each copy, so a stored key always means the private object exists. `document_url` stays until S6.

## Tasks
| ID | Specs | Work | Route | Status | Commit / evidence |
| --- | --- | --- | --- | --- | --- |
| K1 | S1, S3 | `V51` (`document_key`, nullable `document_url`); private upload; private storage accepts PDF and GIF | inline | done | 5a2a426, 0fe07e0 |
| K2 | S2, S3 | Download endpoint; DTO without URL; purge deletes private and public files; no URLs in logs | inline | done | 0fe07e0 |
| K3 | S3 | Back office downloads the file through the shared HTTP client | inline | done | 6b13922 |
| K4 | S4, S5 | Public-to-private copy primitive and opt-in relocation job (`dry-run`, `copy`, `delete-public`) | inline | done | 5a2a426, 0fe07e0 |
| K5 | all | Docs (storage and stores specs, security, schema, deployment, roadmap) and full verification | inline | done | docs commit |

Risk: 1 (migration and persisted files, irreversible public deletion), 2 (sensitive documents, access control), 3 (API, config and shared storage contract).

Delivery: local commits and merge into develop, requested by the user. No push or PR.

Pending: Engram mirror (`odd/kyc-private-documents/tasks`); the server did not connect.

## Log
- L1 (2026-11-30): "Approve plan"
- L2 (2026-11-30): "cancelala dejalo asi" (cancels the scoped recheck of the fix batch, which stays without independent verification).
- L3 (2026-11-30): "haz los commit, no corras pruebas, y pasa a develop los cambios o bueno cierra la rama que estas haciendo o creando"

Verification: first independent review done and its fix batch applied. After the fixes: backend 1431 tests, 0 failures, 1 skipped, and Flyway schema validation on H2. Frontend (238 tests, lint, build) ran before the fixes, which did not change it. Nothing was run after merging the later purchase-invoice-scan commits.
