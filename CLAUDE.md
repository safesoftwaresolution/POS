# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Overview

Monorepo for a retail POS system (sales, real-time inventory, and Colombian DIAN electronic invoicing).

- `backend/` — Java 21 + Spring Boot REST API, structured as a **modular monolith** (vertical slicing).
- `frontend/` — React 19 + Vite + Tailwind CSS 4 SPA. Pure API consumer; contains **no business logic**.

Documentation (Spanish) lives in `backend/docs/` — `_architecture.md`, `_conventions.md`, `_database-schema.md`, `_security.md`, `_roadmap.md` (per-module status/gaps/backlog), and per-module docs under `backend/docs/modules/`. Consult these before non-trivial backend changes; they are the source of truth for conventions.

This repo also has a parallel `.ai/` harness (`.ai/agents.md`) describing a Leader/Implementer/Reviewer/Committer protocol with its own validation script (`.ai/init.ps1` / `init.sh`) and progress log (`.ai/progress/history.md`), authored independently of Claude Code. Its substantive rules (SSOT adherence to `backend/docs/`, no direct schema edits outside Flyway, explicit approval before any commit, never push/amend/rebase without being asked) already match how you should operate here regardless; treat `.ai/progress/history.md` as another source of project history worth checking, and flag (don't silently "fix") any drift you find between `.ai/features.json`/`init.ps1`'s module list and the actual modules under `backend/src/main/java/com/sciencebot/pos/`.

## Commands

All backend commands run from `backend/` (use `.\mvnw.cmd` on this Windows machine, `./mvnw` on Unix):

```powershell
.\mvnw.cmd spring-boot:run                    # Run API on :8080 (default 'dev' profile = file-based H2 in backend/data, no Docker needed)
.\mvnw.cmd test                               # Run all tests
.\mvnw.cmd test -Dtest=SaleServiceImplTest    # Single test class
.\mvnw.cmd test "-Dtest=AuthServiceTest#login_succeeds"   # Single test method
.\mvnw.cmd clean package -DskipTests          # Build production JAR
docker compose up -d                          # Full stack (PostgreSQL + app); db exposed on :5434
```

Frontend commands run from `frontend/` (requires backend running first; Vite proxies `/api` → `http://localhost:8080`):

```powershell
npm install
npm run dev       # Dev server on :3000
npm run build     # Production build
npm run lint      # oxlint
npm run preview   # Preview production build
```

Default login: `admin` / `Password123`. Swagger UI at `http://localhost:8080/swagger-ui.html`.

## Backend Architecture

### Modular monolith with strict encapsulation
Each business module (`auth`, `users`, `categories`, `products`, `services`, `appointments`, `inventory`, `customers`, `credit`, `audit`, `suppliers`, `purchases`, `sales`, `billing`, `reports`, `finance`, `subscriptions`, `payments`, `settings`, `stores`, `businesses`, `legal`, `support`, `notifications`, `storage`, `backoffice`, `voicesales`, `purchaseimports`, `brochures`, `cashregister`, `combos`) is a vertical slice under `com.sciencebot.pos`; each has a `backend/docs/modules/<module>/spec.md`. `billing` is the one exception to the package layout: its public API lives in `billing/api`, `billing/dto` and `billing/exception` (decision pending, see `backend/docs/_roadmap.md`).

- **Module root** — the public API: `[Module]Facade` interface, output DTOs (`[Module]Dto`), input commands (`Create[Module]Command`), and domain events. These are the *only* types other modules may reference.
- **`internal/`** — private implementation, split into `controllers/`, `services/`, `repositories/`, `entities/`, `mappers/`. Classes here should be package-private wherever possible and are invisible to other modules.

**Cross-module rules (enforced by convention — see `backend/docs/_conventions.md`):**
1. A module may only inject *another* module's public `Facade` — never anything under another module's `internal/`.
2. JPA `@Entity` classes never leave their module. All cross-module and external communication uses immutable `record` DTOs.
3. Entity↔DTO mapping lives in dedicated `@Component` classes in `internal/mappers/` — never as private methods inside services.
4. Services: `@Transactional(readOnly = true)` for reads, `@Transactional` for writes; they implement the module's `Facade`.
5. Controllers map `/api/v1/[module]` and talk only to their own module's service.

### Voice assistant (`voicesales`)
Optional cashier assistant (voice or text) that edits the POS ticket through Spring AI tools and never registers a sale: `pedirConfirmacion` only raises a flag and the POS confirms through the normal sales API (a dictated "factura" is a normal sale, never DIAN). Off by default (`voice-sales.enabled`, `voice-sales.agent.enabled`; chat provider via `spring.ai.model.chat`, `none` unless `VOICE_SALES_AGENT_PROVIDER=openai`), and each store also needs the `SUPER_ADMIN` activation (`voice_assistant_stores`; `VoiceStoreGate` answers 403 and the POS hides the panel, asking `GET /voice-sales/availability`). Things that break if undone: `Application` excludes the non-chat OpenAI Spring AI auto-configurations (they demand an API key at boot), and `pom.xml` pins `swagger-annotations*` to the `swagger-core` version (Spring AI drags older ones and `/v3/api-docs` returns 500). The model only passes literal mentions; prices, stock and totals come from the store catalog, and the POS sends only ids and quantities. Spec, tools and the offline/live harness: `backend/docs/modules/voicesales/spec.md`.

### Invoice photos (`purchaseimports`)
Administrator uploads supplier invoice photos, reviews what a vision model read and confirms. Off by default (`purchase-imports.enabled`), and each store also needs the `SUPER_ADMIN` activation. Things that break if undone: reading writes nothing and is signed (`readingToken`) so confirming can require the same photos; confirmation is one transaction around `ProductFacade.createProduct` (stock 0) and `PurchaseFacade.registerPurchase`, with photos uploaded before it and deleted only after checking nothing committed uses them; quantities arrive as decimals so a fraction is rejected, never truncated; evidence goes to `PrivateStorageFacade` (separate private bucket, no URLs). `Product` is `@DynamicUpdate`: without it, saving another field writes back stale stock. Spec: `backend/docs/modules/purchaseimports/spec.md`.

### CQRS read models
The `reports` module (and the read side of `finance`, cash basis) bypasses JPA and uses `JdbcClient` with native SQL aggregations (`SUM`/`COUNT`/`GROUP BY`) to avoid ORM overhead and N+1 problems. Follow this pattern for new read-heavy analytics rather than loading domain entities.

### Concurrency
Stock changes go through `ProductFacade.adjustStock` → one atomic conditional `UPDATE` (`ProductRepository.adjustStockInStore`), so concurrent sales/purchases of the same product never lose an update or oversell. **Do not** reimplement it as `SELECT … FOR UPDATE` + mutate the entity: inside the sale transaction the product is already loaded and Hibernate returns the stale managed instance (this was a real bug; `StockConcurrencyTest` guards it). Billing documents are locked by `reference_code`/sale. Outbound HTTP (Alegra) must use `OutboundHttp.restClient()` (connect/read timeouts), never `RestClient.create()`; downloads of provider-returned links use `OutboundHttp.noRedirectsRestClient()` and validate every redirect hop by hand.

### Presentations (pack and loose unit)
A product has ONE stock counter in its smallest unit (`quantity_available`). A pack is a presentation (`product_presentations`, `V58`) that only changes the delta of the same atomic `adjustStock` (`quantity × units_per_presentation`) and brings its own price and barcode; the base presentation is the product itself. Sale, return and purchase lines (`V59`) keep `quantity` (in the presentation sold, what is invoiced) and `units` (loose units moved): anything that adds up units sold must use `sale_items.units`, never `quantity`. A purchase by presentation takes `quantity` packs at the cost of ONE pack, enters `quantity × factor` units and keeps the product cost per loose unit. Prices always come from the server. Spec: `backend/docs/modules/products/presentations.md`.

### Products sold by weight
A product with `sold_by_weight` (`V77`) keeps stock and line quantities in whole **grams** (still `INT`, same atomic `adjustStock`) while its sale and purchase prices are **per kilo**. Every money amount of such a line comes from `products.WeightPricing.amount` (grams × price ÷ 1000, whole pesos, HALF_UP); any new SQL or code that multiplies a price or cost by units must divide by 1000 for these products (see `ReportDaoJdbc` profitability). Lines copy the flag (`sale_items`/`purchase_items.sold_by_weight`). Until phase P2 validates `KGM` with Alegra, billing refuses a sale with weighed lines before reserving anything (it stays a ticket). Weighed products never have presentations, never go in combos, and the voice assistant and invoice-photo import refuse them. Spec: `backend/docs/modules/products/weighed-products.md`.

### Multi-tenancy (store scoping)
Requests are scoped to a store. `JwtAuthenticationFilter` extracts `storeId` from the JWT and stores it in `TenantContext` (a `ThreadLocal`) for the request, clearing it afterward. The same filter also enforces the subscription read-only mode (403 `SubscriptionReadOnly` on writes outside an allow-list; see `backend/docs/_security.md`). When adding tenant-scoped queries, read the current store via `TenantContext.getStoreId()`. Isolation is manual per service (no Hibernate filter/RLS), and billing/storage operations **require** a store — never fall back to store 1. The `stores` module handles store onboarding/documents; `legal` and `support` are platform back-office modules. `categories` is the one business catalog that is deliberately **global** (no `store_id`) — shared across every store, writable only by `SUPER_ADMIN`. Service categories (`service_categories`, module `services`) are a second global catalog, separate from product categories and offered per store category (see `backend/docs/modules/services/spec.md`, RN-SRV-007).

### Billing adapter strategy
Electronic invoicing is decoupled behind `ElectronicInvoicingProvider` in `billing/internal/adapters/`. Implementation is selected by the `billing.provider` property (`alegra` → `AlegraBillingAdapter`, **the default**; `mock` → `MockBillingAdapter`, only registered when the property is `mock`). An unknown value fails fast; there is no silent fallback to `mock`. Add new providers as adapters selected by this property; don't hardcode a provider in services (the Alegra beans only exist with `billing.provider=alegra`; the `test` profile pins `mock`, so Alegra tests ask for `alegra` explicitly). Sales never call billing: `sales` publishes `SaleCompletedEvent` and `billing` emits asynchronously after commit.

Invoice emission is three steps and **a provider is never called inside a transaction or while holding a row lock**: reserve the invoice (short transaction with a lease, `billing.emission.lease`) → call the provider with no transaction → record the result (short transaction). `InvoiceRetryJob` retries `ERROR`/`PENDING` invoices with growing delay; `REJECTED` and `VALIDATED` are never retried. The decision comes from the provider's legal status, never from the HTTP code. With a business on a shared tax id, a branch's documents use the main store's company, activation and numbering ranges; the source is pinned on the document (`billing_store_id`) and the allocator locks the main store's ranges. Credit and debit notes follow the same three steps (`CreditNoteEmissionTransactions` / `DebitNoteEmissionTransactions`, lease + attempts, `V40`); they have no automatic retry job. Alegra does not assign the consecutive: the system does it with `AlegraNumberAllocator` over `billing_numbering_range` (call it outside any open transaction).

### Billing credentials are per store, never global
**Alegra** (default): there is one **platform token per environment** (`ALEGRA_API_TOKEN_SANDBOX` / `ALEGRA_API_TOKEN_PRODUCTION`, env vars, never in the repo or the DB) and each store is an associated company with its own `company.id` per environment (`store_billing_config.sandbox_company_id` / `production_company_id`), loaded only by `SUPER_ADMIN` through `PUT /api/v1/backoffice/stores/{storeId}/billing/company-id`. Isolation between stores is by `company.id` + `TenantContext`, never by token: `AlegraAccessResolver` throws `BillingNotEnabledException` when a store isn't `ACTIVE` or lacks its `company.id`, and never falls back to another store's. Company onboarding in Alegra and its pitfalls are in `backend/docs/modules/billing/spec.md` ("Alta de una empresa en Alegra").

**Numbering ranges**: `store_billing_config` keeps the numbering-range id each store has active per environment (`sandbox_numbering_range_id` / `production_numbering_range_id`), shared by every provider. Numbering-range writes are guarded (range in use protected, one active range per document type, consecutive never goes backwards) and audited in `numbering_range_audit`. The active range per environment is chosen by the store's `ADMINISTRATOR` (`POST /api/v1/billing/numbering-ranges/{id}/set-default`), not by `SUPER_ADMIN`. Factus was removed (code in a previous step, credentials and `factus_*` names in `V41`); there is no encryption key to manage anymore. See `backend/docs/modules/billing/spec.md`.

- Schema changes go through **Flyway** SQL migrations in `backend/src/main/resources/db/migration/` (`V1__Initial_Schema.sql` … `V57__Payment_Attempts.sql`; the next free version is `V58`). Add the next `V#__Description.sql` — never edit an applied migration. The billing migrations were renumbered from V33–V39 to V38–V44 so they follow the V33–V37 that `main` uses for other modules (see `backend/docs/modules/billing/preproduction.md`). Before picking a version, check the numbers already used on `main` and `develop` too.
### Database & migrations
- Schema changes go through **Flyway** SQL migrations in `backend/src/main/resources/db/migration/` (`V1__Initial_Schema.sql` … `V61__Drop_Inline_Unique_Constraints` (a Java migration in `backend/src/main/java/db/migration/`), `V62__User_Identity_Document`, `V63__Pos_Product_Images_Setting`, `V64__Cash_Movements`, `V65__Discounts_And_Split_Payment`, `V66__Allow_Split_Payment_Cash`, `V67__Share_Store_Email_Inside_Business` (Java), `V68__Split_Payment_Check_On_H2`, `V69__Optional_User_Email`, `V70__Combos`, `V71__Combo_Sale_Lines`, `V72__Sale_Corrections`, `V73__Voice_Assistant_Per_Store`, `V74__Promotions`, `V75__Document_Quota`, `V76__Ticket_Footer`, `V77__Weighed_Products`, `V78__Sale_Payment_Audit`, `V79__Cash_Withdrawals_To_Finance`, `V80__Product_Revenue_Tracking`, `V81__Product_Promotions`, `V82__Sale_Line_Corrections`, `V83__Sale_Vouchers`, `V84__Voucher_Start_Date`, `V86__Payment_Attempts` (`V85` is taken on `main`); the next free version is `V87`). Add the next `V#__Description.sql` — never edit an applied migration. The billing migrations were renumbered from V33–V39 to V38–V44 so they follow the V33–V37 that `main` uses for other modules (see `backend/docs/modules/billing/preproduction.md`). Before picking a version, check the numbers already used on `main` and `develop` too.
- Flyway owns the schema in **both** `dev` and `prod`: `ddl-auto=validate` everywhere, so JPA never generates tables and any drift between entities and the migrated schema fails startup. Only the `test` profile lets Hibernate build the schema (`create-drop`, Flyway disabled); the `V*MigrationSqlTest` classes run Flyway by hand against their own in-memory H2.
- Migrations that touch data must also be safe on H2 (the `dev` default): H2 2.4.x has a known bug validating `CHECK … IN (…)` constraints from a connection other than the one that created them. It also rewrites `col = 'a' OR col = 'b'` into `IN (…)`; use `CASE` in a `CHECK`.

## Frontend Architecture

- `src/pages/` — one component per route: local pages (`/`, `/pos`, `/sales`, `/cash`, `/products`, `/combos` (fixed-price combos of products and packs, `ADMINISTRATOR` only; the POS sells them as one line), `/inventory` with suppliers/returns tabs, `/appointments` (only for stores whose template enables it), `/customers`, `/credit`, `/finance`, `/invoicing`, `/settings`, `/plan` (plan catalog and prices for the `ADMINISTRATOR`; also shows the store subscription and handles plan requests: request, cancel the pending one)), `pages/backoffice/` (`SUPER_ADMIN`, under `/backoffice`; includes the plans page where plan prices are edited and `/backoffice/plan-requests`, where plan requests are approved or rejected; a store's subscription period is set from the store list, `StoresBento` → `StoreSubscriptionModal`); the layout shows a subscription banner (`components/layout/SubscriptionBanner`: trial days left, past due, read-only) and `pages/onboarding/` (`/onboarding/store`); public `/login`, `/register`, `/verify-email`.
- `src/services/http.js` — single HTTP client, plus one `*Api.js` per module on top of it (`services/backoffice/` for back-office calls). Sends cookies (`credentials: include`) and, right after login, a `Bearer` header from an **in-memory** token. Tokens are never written to `localStorage` (the `HttpOnly` cookies `jwt_token`/`refresh_token` carry the session); only the non-sensitive profile (`pos_user`) is persisted. Refreshes transparently on 401; when it cannot, it fires `auth:session-expired` and `AuthContext` closes the UI session. Route all backend calls through these.
- `src/context/` — `BusinessContext` (negocio con varias sucursales del `ADMINISTRATOR` dueño y su sucursal activa; `hooks/useBusiness`; el selector de sucursal está en `components/business/` y la página en `/business`), `AuthContext` (session), `StoreTemplateContext` (the store's templates, from its category, via `hooks/useStoreTemplate`; they only gate modules such as Appointments: use `features` from `utils/templateFeatures.js` and `<RequireFeature>` in `App.jsx`; there are no per-store visual themes, the brand is always PosBento orange, see `DESIGN.md` §2.1b), `ThemeContext` (light/dark, persisted in `localStorage`; Tailwind class-based dark mode) and `ModalContext`.
- **Styling**: use the semantic Tailwind tokens defined in `src/index.css` (`bg-card`, `bg-page`, `border-line`, `text-ink`, `text-ink-soft`, `text-ink-muted`, `bg-brand`, `bg-solid`) instead of hardcoded hex + `dark:` pairs — they follow the theme automatically. Build new screens with the shared components in `src/components/ui/` (`Button`, `Badge`, `Card`, `Modal`, `Input`/`Select`, `EmptyState`, `PageHeader`). Visual spec: `DESIGN.md`.
- **Routing**: pages are lazy-loaded in `App.jsx`; role-restricted routes use `<RequireRole roles={[...]}>` and must mirror the backend `@PreAuthorize` rules (also hide the sidebar link). Public pages (`/legal/:slug`, `/support`) live in `src/pages/public/`.
- **Shared hooks and helpers (use them, don't re-implement)**: `hooks/useLoad` is the way a page loads data (`const { data, loading, error, reload } = useLoad(fetcher, deps, { initial, autoRefresh })`; it discards stale responses, `reload()` is silent, `reload({ silent: false })` shows the spinner; never write `useEffect(() => { load(); }, [load])` + `setLoading` by hand, oxlint's `set-state-in-effect` rule flags it). Also `useAuth`, `useModal`, `useTheme` (the context objects live in `context/contexts.js`), `usePermissions` (role flags mirroring the backend `@PreAuthorize`), `useDebouncedValue`, `useTransientFlag`, `useNow`, `useUnreadNotifications`, `useVoiceAgent` (cashier assistant; its ticket translation lives in `utils/agentTicket.js`). Formatting lives in `utils/format.js` (`money`, `formatNumber`, `formatDateTime`, `formatDateTimeFull`, `formatLongDate`, `formatCop`), list normalization in `utils/asList.js`, the low stock rule in `utils/stockCheck.js` (`isLowStock`: stock at or below the product's own `minStock`, 0 included, same as the backend; `parseMinStock` for form values), role labels in `constants/roles.js`, pagination in `components/ui/Pager`. A file that exports components must export only components (Vite fast refresh), so helpers and hooks go in their own files.
- **Frontend tests**: Vitest + jsdom (`npm test`, also run by CI). Hooks and utilities that more than one page depends on carry tests next to them (`*.test.js`). `npm run lint` must stay at 0 warnings.
- Barcodes are rendered client-side with JsBarcode (Code 128).

## Environment

Backend config is env-var driven (see README "Variables de Entorno"): `SPRING_PROFILES_ACTIVE`, `SPRING_DATASOURCE_*`, `JWT_SECRET`, `JWT_EXPIRATION_MS`, `JWT_COOKIE_SECURE`, `APP_FRONTEND_URL` (also the CORS origin), `EMAIL_PROVIDER`/`SMTP_*`, `SEED_SUPERADMIN_PASSWORD`, `BILLING_PROVIDER`, `R2_*`. See `backend/docs/_deployment.md` for the full list. Only the `dev` profile seeds the `admin` user and demo data. The frontend needs no env vars.

Roles: `SUPER_ADMIN` (platform/back-office level, no `store_id` — SaaS metrics, store lifecycle/KYC, legal docs, support, and the only role allowed to write the global `categories` catalog), `ADMINISTRATOR` (full control of one store), `SUPERVISOR` (purchases, inventory, customers, invoice retries), `SELLER` (cash sales, catalog). All but `SUPER_ADMIN` carry a `store_id` and are scoped to their own tenant.
