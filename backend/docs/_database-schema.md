<!-- doc-version: 1.9.1 | last-updated: 2026-12-12 -->
# Esquema de Base de Datos — Vista Global

Fuente de verdad: las migraciones Flyway en `src/main/resources/db/migration/` (hoy `V1` … `V55`, continuas; las `V33` … `V37` son de otros módulos y las `V38` … `V44` de facturación). Este documento es el mapa;
el DDL columna a columna vive en las migraciones y, para los módulos con tablas propias complejas, en su `spec.md`.

## Diagrama Entidad-Relación

```mermaid
erDiagram
    STORES ||--o{ USERS : emplea
    STORES ||--o{ PRODUCTS : cataloga
    STORES ||--o{ CUSTOMERS : atiende
    STORES ||--o{ SUPPLIERS : compra_a
    STORES ||--o{ SALES : vende
    STORES ||--o{ PURCHASES : compra
    STORES ||--o{ INVENTORY_MOVEMENTS : registra
    STORES ||--|| SETTINGS : configura
    STORES ||--o{ NOTIFICATIONS : recibe
    STORES ||--o{ STORE_DOCUMENTS : adjunta
    STORES }o--|| STORE_CATEGORIES : clasifica
    STORES ||--o{ SUPPORT_TICKETS : abre
    STORES ||--|| STORE_BILLING_CONFIG : habilita
    STORES ||--o{ NUMBERING_RANGE_AUDIT : audita
    STORES ||--o{ ELECTRONIC_INVOICES : emite
    STORES ||--o{ ELECTRONIC_CREDIT_NOTES : emite
    STORES ||--o{ ELECTRONIC_DEBIT_NOTES : emite
    STORES ||--o{ PRODUCT_SUBCATEGORIES : define
    STORES ||--|| STORE_SUBSCRIPTIONS : suscribe
    STORES ||--o{ SUBSCRIPTION_EVENTS : historial
    STORES ||--o{ PLAN_REQUESTS : solicita
    USERS ||--o{ PURCHASES : registra
    USERS ||--o{ SALES : registra
    USERS ||--o{ INVENTORY_MOVEMENTS : audita
    USERS ||--o{ REFRESH_TOKENS : posee
    USERS ||--o{ EMAIL_VERIFICATION_TOKENS : verifica
    CATEGORIES ||--o{ PRODUCTS : clasifica
    CATEGORIES ||--o{ PRODUCT_SUBCATEGORIES : subdivide
    PRODUCT_SUBCATEGORIES ||--o{ PRODUCTS : clasifica
    PRODUCTS ||--o{ PURCHASE_ITEMS : contiene
    PRODUCTS ||--o{ SALE_ITEMS : contiene
    PRODUCTS ||--o{ INVENTORY_MOVEMENTS : registra
    CUSTOMERS ||--o{ SALES : asocia
    SUPPLIERS ||--o{ PURCHASES : vende
    PURCHASES ||--o{ PURCHASE_ITEMS : desglosa
    SALES ||--o{ SALE_ITEMS : desglosa
    SALES ||--o{ SALE_RETURNS : devuelve
    SALE_RETURNS ||--o{ SALE_RETURN_ITEMS : desglosa
    SALE_ITEMS ||--o{ SALE_RETURN_ITEMS : referencia
    SALES ||--|| ELECTRONIC_INVOICES : factura
    SALES ||--o{ ELECTRONIC_CREDIT_NOTES : anula
    SALES ||--o{ ELECTRONIC_DEBIT_NOTES : ajusta
    PARAMETER_TOPICS ||--o{ PARAMETER_VALUES : agrupa
```

## Inventario de tablas por módulo

| Módulo | Tabla | Migración | Notas |
|---|---|---|---|
| users / auth | `users` | V1, V3 (`store_id`), V7 (`email_verified`), V28 (`avatar_url`), V62 (`document_type`, `document_number`), V69 (`email` opcional) | `store_id` nulo solo para `SUPER_ADMIN` |
| auth | `refresh_tokens` | V4 | Hash SHA-256, `family_id`, rotación |
| auth | `email_verification_tokens` | V7 | Hash del token, `used_at`, expira |
| categories | `categories` | V1 | **Global** (sin `store_id`) |
| categories | `product_subcategories` | V12 | Por local; única por (`store_id`, `category_id`, `name`) |
| products | `products`, `product_lots` | V1, V2 (`tax_rate`, `unspsc_code`), V3, V12 (`subcategory_id`), V27 (`product_lots`: lotes de vencimiento) | Único por local: `internal_code` y `barcode` (V9) |
| appointments | `appointments` | V34 | Agenda de citas por local (solo plantilla `APPOINTMENTS`); copia `customer_name`/`service_name`; `CK_appointments_range` (`end_at > start_at`) |
| services | `services`, `service_categories`, `service_category_store_categories` | V29, V37 (categorías de servicios propias; `services.category_id` apunta a `service_categories`; la tabla de enlace ofrece cada categoría a categorías de local, sin enlaces = todas) | Catálogo sin stock; único por local: `code` (`UK_services_store_code`); `service_categories.name` único |
| customers | `customers` | V1, V2 (campos DIAN), V3, V30 (`created_by`, `updated_by` y sus nombres de usuario) | Un "Cliente General" por local |
| audit | `audit_log` | V30 | Bitácora genérica por entidad; sin FK a `users` |
| credit | `credit_accounts`, `credit_movements` | V31 | Fiado: saldo atómico por cliente y libro inmutable; único por local: `customer_id` (`UK_credit_accounts_store_customer`) |
| finance | `finance_movements`, `fixed_costs` | V48 | Egresos e ingresos manuales con fecha real (`type` EXPENSE/INCOME) y costos fijos mensuales con día de cobro opcional; único por local: `name` (`UK_fixed_costs_store_name`) |
| suppliers | `suppliers` | V1, V3 | |
| inventory | `inventory_movements` | V1, V9 (`store_id`) | Kardex; `previous_stock` / `new_stock` |
| purchases | `purchases`, `purchase_items` | V1, V5 (`idempotency_key`), V9 | Única (`supplier_id`, `invoice_number`) |
| sales | `sales`, `sale_items` | V1, V5, V8 (`payment_method`), V9, V13 (`tax_rate`, `tax_amount`), V29 (`item_type`, `service_id` y copia facturada; `product_id` opcional), V71 (`combo_id`; `CK_sale_items_target` admite `COMBO`) | `idempotency_key` único (global) |
| sales | `sale_returns`, `sale_return_items` | V10, V29 (`service_id`; `product_id` opcional) | Cada ítem apunta al `sale_item` exacto |
| sales | `sale_correction_requests` | V72 (también `sales.voided_at`, `voided_by`) | Solicitudes de revisión; `pending_sale_id` único; las lecturas de ventas filtran `voided_at IS NULL` |
| voicesales | `voice_assistant_stores` | V73 | Locales con el asistente de caja activado por el `SUPER_ADMIN`; PK = id del local |
| sales | `sale_item_components` | V71 | Copia de los productos que movió una línea de combo (`units` sueltas por línea); la usan devoluciones y reportes |
| combos | `combos`, `combo_items` | V70 | Combos de precio fijo por local (`sale_price`, `tax_rate` propio, `active`); cada ítem es un producto y, opcional, una presentación con su cantidad |
| settings | `settings` | V1, V3, V16 (se quitan columnas Factus) | PK = id del local |
| settings | `parameter_topics`, `parameter_values` | V6 | Catálogos dinámicos (`PAYMENT_METHODS`, …) |
| stores | `store_categories`, `store_category_templates`, `store_templates`, `stores`, `store_documents` | V3, V7 (`rejection_reason`, estado `REJECTED`), V33 (`store_categories.template`), V35 (`store_categories.theme`), V36 (`store_category_templates`: plantillas de la categoría; `store_templates`: extras por local; ambas PK compuesta) | Onboarding y KYC |
| legal | `legal_documents` | V3 | `slug` único |
| support | `support_tickets` | V3 | `ticket_number` único |
| notifications | `notifications` | V11 | Por local; `read` |
| billing | `electronic_invoices` | V2, V5, V13 (`store_id`), V38 (`provider_document_id`), V39 (`attempts`, `processing_started_at`, `next_retry_at`), V42 (`environment`), V75 (`quota_counted_at`) | Una por venta; `provider_document_id` también en las notas; V39: reserva (lease) de la emisión y reintento automático; V42: entorno con el que se emitió (nullable); V75: cuándo la factura empezó a contar en el cupo anual del plan (null = no cuenta) |
| billing | `billing_document_quota` | V75 | PK = `plan_store_id` (FK a `stores`, el local del plan); `period_anchor` = primera activación de la facturación, el año del cupo se renueva cada 12 meses desde ahí (RN-BILL-022) |
| billing | `billing_document_quota_grants` | V75 | Documentos extra por año del cupo (`period_start`), con `reason` y `granted_by`; `CHECK (documents > 0)`; solo inserciones |
| billing | `store_billing_config` | V14, V38 (`*_company_id`), V41 (se borran las credenciales Factus), V42 (sin CHECK de `status`) | PK = `store_id`; sin secretos |
| billing | `billing_company_profile` | V42 | Datos fiscales del local (RUT) para su empresa en el proveedor; PK = `store_id` |
| billing | `numbering_range_audit` | V15, V17 | Bitácora de rangos |
| billing | `electronic_credit_notes` | V18, V38 (`provider_document_id`), V40 (`attempts`, `processing_started_at`) | `reference_code` único global; V40: reserva (lease) de la emisión |
| billing | `electronic_debit_notes` | V19, V38 (`provider_document_id`), V40 (`attempts`, `processing_started_at`) | `reference_code` único global; V40: reserva (lease) de la emisión |
| billing | `billing_numbering_range` | V38 | Rangos de numeración locales (Alegra): único `(store_id, environment, document, prefix, resolution_number)` |
| billing | `billing_document_number` | V38 | Libro de números asignados: único por referencia y por `(range_id, number)` |
| subscriptions | `store_subscriptions` | V50 | PK/FK = `store_id` (una por local); `kind` TRIAL/PAID/COURTESY; `current_period_end` nulo = cortesía sin vencimiento; `last_notified_*` para el job de avisos (T4) |
| subscriptions | `subscription_events` | V50 | Historial de solo inserción (`event_type`, `detail`, `performed_by`) |
| stores | `plan_extra_packs` | V51 | Paquetes adicionales de documentos de un plan (solo catálogo); único `(plan_code, documents)`; catálogo global, sin `store_id` |
| payments | `payment_attempts` | V86 | Intentos de pago en línea con Wompi; `reference` y `provider_transaction_id` únicos; FK `store_id`; índices `(purpose, purpose_id)` y `(status, updated_at)` |
| subscriptions | `plan_requests` | V50, V87 | Solicitudes de plan del local; `amount` fijado al solicitar; índices `(status, created_at)` y `(store_id, status)` |

`backoffice` y `storage` no tienen tablas propias (`backoffice` opera sobre `users` y `stores`; `storage` guarda en Cloudflare R2).

## Tabla `refresh_tokens` (módulo auth)
Sesiones de refresh token rotativas (`V4__Refresh_Tokens.sql`).

| Columna | Tipo | Notas |
|---|---|---|
| id | BIGSERIAL PK | |
| token_hash | VARCHAR(64) UNIQUE | SHA-256 del token opaco (nunca se guarda en claro) |
| user_id | BIGINT | `FK_refresh_tokens_user` → `users(id)` |
| family_id | VARCHAR(36) | Agrupa los tokens rotados de una sesión (revocación en cadena) |
| store_id | BIGINT NULL | Sucursal activa de la sesión (`V46`); NULL = el local del usuario. Sin FK a propósito: se valida al renovar. La rotación la hereda |
| expires_at | TIMESTAMP | |
| revoked | BOOLEAN | |
| created_at / updated_at | TIMESTAMP | |

## Tabla `store_billing_config` (módulo billing)
Habilitación de facturación electrónica **por local** (`V14__Store_Billing_Config.sql`).
Relación 1 a 1 con `stores`: la PK **es** el `store_id`. DDL completo en `modules/billing/spec.md`.

| Columna | Tipo | Notas |
|---|---|---|
| store_id | BIGINT PK | `FK_store_billing_config_store` → `stores(id)` |
| status | VARCHAR(30) | Etapa de habilitación: `NOT_REQUESTED`, `IN_SETUP`, `ACTIVE`, `SUSPENDED`. Sin CHECK desde V42 (se valida en Java) |
| status_reason | VARCHAR(500) | Motivo obligatorio para `SUSPENDED` |
| environment | VARCHAR(12) | `SANDBOX` o `PRODUCTION` (CHECK) |
| sandbox_numbering_range_id / production_numbering_range_id | INT | Rango de numeración activo por entorno (V41 borró las columnas de credenciales Factus) |
| sandbox_company_id / production_company_id | VARCHAR(64) | `company.id` del proveedor (Alegra) por entorno, V38; no es secreto |
| updated_by | VARCHAR(100) | Último usuario que modificó la configuración |
| created_at / updated_at | TIMESTAMP | |

## Tabla `user_deletion_audit` (módulo users, V26)

Registro inmutable (solo inserciones) de cada borrado definitivo de usuario: `user_id`, `username`, `full_name`, `email`, `role`, `store_id` (copia de los datos), `kind` (`PERMANENT` o `UNVERIFIED`), `performed_by` y `created_at`. Sin llave foránea a propósito: sobrevive al usuario y al local. Sin datos sensibles. Se escribe en la misma transacción del borrado y se lee en `GET /api/v1/backoffice/user-deletions` (`SUPER_ADMIN`). Los locales eliminados quedan en `store_status_audit` (`new_status = 'DELETED'`).

## Tabla `store_status_audit` (módulo stores)
Historial inmutable de cambios de estado de un local (`V18__Store_Status_Audit.sql`). Solo se inserta.

| Columna | Tipo | Notas |
|---|---|---|
| id | BIGSERIAL PK | |
| store_id | BIGINT | `FK_store_status_audit_store` → `stores(id)` |
| previous_status | VARCHAR(30) | Nulo en el registro inicial y en el respaldo de V18 |
| new_status | VARCHAR(30) | `PENDING_VERIFICATION`, `ACTIVE`, `REJECTED`, `SUSPENDED`, `INACTIVE` |
| reason | VARCHAR(255) | Motivo (rechazos) |
| performed_by | VARCHAR(100) | Usuario autenticado; nulo en el respaldo de V18 |
| created_at | TIMESTAMP | |

`V20__Store_Status_Audit_Snapshot.sql` elimina la FK a `stores` y añade `store_name`, `store_email` y `store_tax_id` (copia de los datos del local en cada evento, rellenada para las filas previas). Así la auditoría sobrevive a la eliminación definitiva de un local; `new_status` admite también `DELETED`.

Índices: `IDX_store_status_audit_store(store_id, created_at)`, `IDX_store_status_audit_status(new_status, created_at)`.

## Tabla `plans` y columna `stores.plan_code` (módulo stores)
`V22__Store_Plans.sql`. `plans`: `code` PK (`BASIC`, `STANDARD`, `PRO` y, desde `V51`, `ENTERPRISE`), `name`, `max_additional_users` (usuarios activos permitidos además del administrador) y `sort_order`. `stores.plan_code` VARCHAR(20) NOT NULL, `DEFAULT 'BASIC'`, `FK_stores_plan` → `plans(code)`; los locales que ya existían pasaron a `PRO`. En `store_status_audit`, `new_status` admite también `PLAN_CHANGED` y `SALES_RESET`. `V49__Plan_Prices.sql` agrega `monthly_price` y `yearly_price` (`DECIMAL(12,2)`, nulos: sin valor sembrado, `NULL` = precio aún no definido; sin `CHECK`, se valida en la aplicación). No cambia límites ni `stores.plan_code`.

`V51__Plan_Catalog.sql` (catálogo de 4 planes; solo catálogo: nada de esto cuenta ni bloquea la facturación DIAN): `plans` gana `included_documents_per_year` INT (nulo = sin cupo definido o sin facturación) y `billing_included` BOOLEAN NOT NULL DEFAULT FALSE. Tabla nueva `plan_extra_packs`: `id` BIGSERIAL PK, `plan_code` VARCHAR(20) con FK `FK_plan_extra_packs_plan` → `plans(code)`, `documents` INT (> 0) y `price` DECIMAL(12,2) (≥ 0), único por (`plan_code`, `documents`) (`UQ_plan_extra_packs_plan_documents`); sin `CHECK` (H2 2.4.x): los rangos se validan en la aplicación. Datos: los nombres pasan a Emprendedor (`BASIC`), Negocio (`STANDARD`) y Profesional (`PRO`); se inserta `ENTERPRISE` "Empresa" (`max_additional_users` 20, `sort_order` 4); el precio mensual de la imagen comercial (39.900, 59.900, 89.900 y 129.900) se escribe solo donde `monthly_price` era `NULL` y el anual no se toca; documentos y facturación: Emprendedor `NULL`/falso, Negocio 300/verdadero, Profesional 1.500/verdadero y Empresa 5.000/verdadero; paquetes de 60 documentos por 26.000 y de 140 por 60.000 solo para Negocio y Profesional. No cambia ningún `stores.plan_code` ni los `max_additional_users` de los tres planes existentes.

## Tabla `store_user_audit` (módulo stores)
Historial inmutable de asignaciones de usuarios a locales hechas por el SUPER_ADMIN (`V21__Store_User_Audit.sql`). Solo se inserta. Sin FKs a `stores` ni `users`: guarda copia de los datos (`store_name`, `username`, `full_name`, `role`) para sobrevivir a borrados.

| Columna | Tipo | Notas |
|---|---|---|
| id | BIGSERIAL PK | |
| store_id / user_id | BIGINT | Sin FK (snapshot) |
| store_name, username, full_name, role | VARCHAR | Copia al momento de la asignación |
| action | VARCHAR(20) | `OWNER_ASSIGNED` |
| performed_by | VARCHAR(100) | SUPER_ADMIN que la hizo |
| created_at | TIMESTAMP | |

## Tablas `businesses` y `business_audit`, columna `stores.business_id` (módulo businesses, V45)
`V45__Businesses.sql`. `businesses` agrupa varios locales (sucursales) de un mismo dueño: `owner_user_id` (FK `users`, `UNIQUE`: un usuario es dueño de un solo negocio), `main_store_id` (FK `stores`, `UNIQUE`), `billing_mode` (`SEPARATE_TAX_ID` / `SHARED_TAX_ID`), `catalog_mode` (`INDEPENDENT`; `SHARED` reservado para la fase 2) y `max_branches` (sucursales permitidas además de la principal, que no cuenta). Los modos son `VARCHAR` sin `CHECK … IN` (bug de H2): los valida el enum de Java. `stores.business_id` es nullable (`FK_stores_business`, índice `IDX_stores_business`); un local sin negocio no cambia. `business_audit` es un historial inmutable sin FKs (copia de datos) con `action` (`CREATED`, `UPDATED`, `BRANCH_ADDED`, `BRANCH_REMOVED`, `BRANCH_CREATED`, `DISSOLVED`, `BILLING_MODE`), `affected_store_id`, `detail` y `performed_by`.

## Columna `billing_store_id` en los documentos de facturación (módulo billing, V47)
`V47__Billing_Document_Billing_Store.sql` agrega `billing_store_id BIGINT NULL` a `electronic_invoices`, `electronic_credit_notes` y `electronic_debit_notes`: el local de cuya empresa y numeración salió el documento cuando no es el suyo (negocio con NIT compartido, ver `modules/businesses/spec.md`). `NULL` = el propio local, que es lo que tienen todos los documentos existentes. Se fija al reservar la emisión y no cambia. Sin FK a propósito (dato histórico del documento).

## Tablas `store_subscriptions`, `subscription_events` y `plan_requests` (módulo subscriptions, V50)
`V50__Store_Subscriptions.sql`. Sin `CHECK` (los valores se validan en la aplicación). Fechas `TIMESTAMP` (`LocalDateTime`). El estado efectivo (`TRIALING`, `ACTIVE`, `PAST_DUE`, `READ_ONLY`) **no se guarda**: se calcula al leer. El plan vigente sigue siendo `stores.plan_code`.

| Tabla | Columnas |
|---|---|
| `store_subscriptions` | `store_id` BIGINT PK y FK → `stores(id)`; `kind` VARCHAR(10) (`TRIAL`, `PAID`, `COURTESY`); `current_period_start` TIMESTAMP; `current_period_end` TIMESTAMP nulo (cortesía sin fin); `last_notified_state` VARCHAR(20) y `last_notified_period_end` TIMESTAMP nulos (job de avisos); `created_at`, `updated_at` |
| `subscription_events` | `id` BIGSERIAL PK; `store_id` FK; `event_type` VARCHAR(30) (`BACKFILLED`, `TRIAL_STARTED`, `PLAN_REQUESTED`, `REQUEST_CANCELED`, `REQUEST_APPROVED`, `REQUEST_REJECTED`, `PERIOD_SET`); `detail` VARCHAR(500); `performed_by` VARCHAR(100); `created_at`. Índice `IDX_subscription_events_store (store_id, created_at)` |
| `plan_requests` | `id` BIGSERIAL PK; `store_id` FK; `plan_code` FK → `plans(code)`; `billing_cycle` (`MONTHLY`, `YEARLY`); `amount` DECIMAL(12,2); `status` (`PENDING`, `APPROVED`, `REJECTED`, `CANCELED`); `requested_by`, `created_at`, `reviewed_by`, `reviewed_at`, `payment_reference` VARCHAR(200), `rejection_reason` VARCHAR(500); `payment_channel` VARCHAR(10) NOT NULL por defecto `SUPPORT` (`ONLINE`, `SUPPORT`; V87, sin `CHECK`). Índices `IDX_plan_requests_status_created (status, created_at)` y `IDX_plan_requests_store_status (store_id, status)` |

Relleno de la migración (S9): una fila `COURTESY` sin fin y un evento `BACKFILLED` por cada local `ACTIVE`, `SUSPENDED` o `INACTIVE`; los `PENDING_VERIFICATION` y `REJECTED` no reciben nada (la prueba se abre al aprobarlos). `StorePurgeDao.purge` borra las tres tablas del local antes de borrar el local.

## Tabla `password_reset_tokens` (módulo auth)
Tokens de recuperación de contraseña (`V19__Password_Reset_Tokens.sql`), mismo esquema que `email_verification_tokens`: `token_hash` (SHA-256, único), `user_id` (FK `users`), `expires_at`, `used_at`, `created_at`. Índice `IDX_prt_user(user_id)`.

## Tabla `numbering_range_audit` (módulo billing)
Bitácora de cambios sobre rangos de numeración DIAN (`V15`, ampliada en `V17`).

| Columna | Tipo | Notas |
|---|---|---|
| id | BIGSERIAL PK | |
| store_id | BIGINT | `FK_numbering_range_audit_store` → `stores(id)` |
| range_id | BIGINT | Id del rango en el proveedor (heredado de Factus), no es FK local |
| action | VARCHAR(20) | CHECK: `CREATE`, `DELETE`, `ACTIVATE`, `DEACTIVATE`, `UPDATE_CURRENT`, `SET_DEFAULT` (V17) |
| previous_value / new_value | VARCHAR(50) | Valor antes y después del cambio |
| performed_by | VARCHAR(100) | Usuario autenticado que ejecutó la acción |
| created_at | TIMESTAMP | |

## Compras desde fotos de factura (módulo purchaseimports, V52–V53)
- `purchase_line_aliases`: por local, proveedor y descripción normalizada, a qué producto corresponde la línea y cuántas unidades trae el empaque (única por los tres primeros campos; unidades ≥ 1).
- `purchase_import_settings`: regla de costo por local (`cost_includes_tax`, por defecto `TRUE`) y activación de la lectura (`reading_enabled`, por defecto `FALSE`, `V55`).
- `purchase_invoice_audits` (una por compra) y `purchase_invoice_photos`: quién confirmó, cuándo, lo leído, lo confirmado y por foto su clave privada y huella SHA-256. La aplicación no las actualiza ni borra.
- `purchase_invoice_orphan_files`: archivos de una confirmación fallida pendientes de limpieza manual.

## Catálogo / brochure del local (módulo brochures, V56)
- `store_brochure_links`: una fila por local (PK `store_id`) con el código aleatorio de su página pública (`public_code`, único).
- `store_brochure_files`: archivos del catálogo por local (`title`, `file_key` único, `file_url`, `content_type`, `size_bytes`, `position`). Los objetos viven en R2 bajo `brochure/tienda-{id}/`.

## Presentaciones de producto (módulo products, V58)
- **`product_presentations`**: `id`, `store_id`, `product_id`, `name` (60), `units_per_presentation` (≥ 2, validado en Java), `sale_price`, `barcode` (nullable; único por tienda: `UK_product_presentations_store_barcode`, los nulos no chocan), `unit_measure_code` (DIAN, nullable), `active`, `created_at`, `updated_at`. Índice `(store_id, product_id)`. La presentación base (factor 1) es el propio producto: no se almacena aquí.
- **`sale_items`**: `presentation_id` (NULL = unidad suelta), `presentation_name` (copia), `units INT NOT NULL` (unidades sueltas que descontó la línea; backfill `units = quantity`).
- **`sale_return_items`**: `units INT NOT NULL` (unidades sueltas que repone; backfill `units = quantity`).
- `V59`: `purchase_items` gana `presentation_id`, `presentation_name` y `units` (backfill `units = quantity`). `quantity` y `unit_cost` son lo que factura el proveedor (paquetes y costo de un paquete); `units` es lo que entró al stock.
- `V60`: `stores.uses_pos`.
- `V61` (migración Java, `db/migration/`): quita las `UNIQUE` globales de `V1` en `products.internal_code`/`barcode`, `customers.identification` y `suppliers.tax_id` que en H2 sobrevivían a `V25`. La unicidad es por local.

## Promociones de producto (módulo promotions, V81)
- `product_promotions`: `id`, `store_id`, `name` (60, único por local), `product_id` (FK `products`), `presentation_id` (FK `product_presentations`, NULL = unidad suelta), `promo_price` DECIMAL(12,2), `starts_on`/`ends_on` DATE (ambos incluidos, `CK_product_promotions_period`), `created_at`, `updated_at`.
- `sale_items.product_promotion_id`, `promotion_name` (60) y `regular_unit_price`: copia de lo que usó la línea, **sin FK** (borrar la promoción no toca ventas hechas). NULL en las ventas sin promoción de producto.

## Productos seguidos (módulo products, V80)
- `products.track_revenue BOOLEAN NOT NULL DEFAULT FALSE`: el administrador lo marca para ver en Ventas cuánto generó el producto (`GET /reports/tracked-products`). Solo columna nueva; todos los productos existentes quedan sin marcar.

## Productos fijados en el punto de venta (módulo products, V88)
- `user_product_pins`: `id`, `user_id` (FK `users`), `product_id` (FK `products`), `created_at`; única por usuario y producto (`UK_user_product_pins`). Preferencia personal: las dos FK son `ON DELETE CASCADE`.

## Combos (módulo combos, V70–V71)
- `combos`: `id`, `store_id`, `name` (100), `sale_price`, `tax_rate`, `active`, `created_at`, `updated_at`. Índice `IDX_combos_store`.
- `combo_items`: `combo_id`, `product_id`, `presentation_id` (nulo = unidad suelta), `quantity`. Índice `IDX_combo_items_combo`.
- `V71`: `sale_items.combo_id` (FK a `combos`); `CK_sale_items_target` se reescribe con `CASE` (bug de H2 con `IN`/`OR`): `PRODUCT`, `SERVICE` o `COMBO`, cada uno con solo su id. `sale_item_components` (`sale_item_id`, `product_id`, `presentation_id`, `units`). Detalle en `modules/combos/spec.md` y `modules/sales/spec.md`.

## Turnos de caja (módulo cashregister, V57)
- `cash_sessions`: un turno por usuario (`open_user_id` único mientras está abierto), con fondo inicial, y al cerrar el esperado, el contado y la diferencia congelados.
- `cash_session_totals`: total vendido por método de pago, congelado al cerrar. `cash_register_settings`: si el local exige turno para vender (`required`, `FALSE` por defecto).
- `sales`, `credit_movements` y `sale_returns` ganan `cash_session_id` (nulo en lo anterior); `sale_returns.cash_refund` es el efectivo devuelto.

## Columna `document_key` en `store_documents` (módulo stores, V54)
Clave del archivo en el almacenamiento privado. `document_url` pasa a ser opcional: solo la tienen los documentos subidos antes del traslado, y la API no la devuelve.

## Convenciones
- Motor: PostgreSQL 16 (prod), H2 en modo PostgreSQL (dev, **en archivo** `./data/app_db`; tests, en memoria).
- Normalización: 3FN.
- PKs: `BIGSERIAL` / `GENERATED BY DEFAULT AS IDENTITY`. Excepciones: `settings`, `store_billing_config` y `billing_company_profile` usan como PK el
  `id` del local (relación 1 a 1 con `stores`), asignada explícitamente por el servicio.
- Multi-tenancy: toda tabla de negocio lleva `store_id` (excepto `categories`, global). Ver `_security.md`.
- Timestamps: `created_at`, `updated_at` en las tablas maestras.
- Borrado lógico: campo `active BOOLEAN DEFAULT TRUE`.
- Tipos monetarios: `DECIMAL(12,2)`.
- Nombres de tablas: snake_case, plural.
- FKs: `FK_<tabla>_<referencia>` (ej. `FK_products_category`).
- Índices: `IDX_<tabla>_<campo>`.

## Índices existentes (verificados contra las migraciones)
| Índice | Tabla.Campo | Migración |
|---|---|---|
| IDX_users_store, IDX_users_email_verified | users(store_id), users(email_verified) | V3, V7 |
| IDX_products_store, IDX_customers_store, IDX_suppliers_store, IDX_settings_store | `store_id` | V3 |
| IDX_sales_store, IDX_purchases_store, IDX_movements_store | `store_id` | V9 |
| IDX_stores_status, IDX_stores_email_verified | stores | V3 |
| IDX_legal_slug, IDX_legal_published | legal_documents | V3 |
| IDX_tickets_type_status, IDX_tickets_number | support_tickets | V3 |
| IDX_refresh_tokens_user / _family / _expires | refresh_tokens | V4 |
| IDX_param_values_topic, IDX_param_values_active | parameter_values | V6 |
| IDX_evt_user | email_verification_tokens(user_id) | V7 |
| IDX_sale_returns_sale / _store, IDX_sale_return_items_sale_item | devoluciones | V10 |
| IDX_notifications_store | notifications(store_id) | V11 |
| IDX_subcategories_store / _category | product_subcategories | V12 |
| IDX_electronic_invoices_store / _store_status | electronic_invoices | V13 |
| IDX_store_billing_config_status | store_billing_config(status) | V14 |
| IDX_numbering_range_audit_store_range | numbering_range_audit(store_id, range_id) | V15 |
| IDX_electronic_credit_notes_store / _store_status / _bill | electronic_credit_notes | V18 |
| IDX_electronic_debit_notes_store / _store_status / _bill | electronic_debit_notes | V19 |
| IDX_product_lots_product, IDX_product_lots_store_expiration | product_lots(product_id), product_lots(store_id, expiration_date) | V27 |
| IDX_services_store_active | services(store_id, active) | V29 |
| IDX_appointments_store_start | appointments(store_id, start_at) | V34 |
| IDX_audit_log_entity | audit_log(store_id, entity_type, entity_id, created_at) | V30 |
| IDX_credit_accounts_store_balance | credit_accounts(store_id, balance) | V31 |
| IDX_credit_movements_account | credit_movements(account_id, created_at) | V31 |
| IDX_credit_movements_sale | credit_movements(sale_id) | V31 |
| IDX_finance_movements_store_date | finance_movements(store_id, movement_date) | V48 |
| IDX_sale_items_service | sale_items(service_id) | V29 |
| IDX_combos_store, IDX_combo_items_combo | combos(store_id), combo_items(combo_id) | V70 |
| IDX_sale_items_combo, IDX_sale_item_components_item / _product | sale_items(combo_id), sale_item_components(sale_item_id), sale_item_components(product_id) | V71 |
| IDX_electronic_invoices_quota, IDX_billing_document_quota_grants_period | electronic_invoices(store_id, quota_counted_at), billing_document_quota_grants(plan_store_id, period_start) | V75 |

Búsquedas por `barcode`, `internal_code` e `identification` se resuelven con las restricciones `UNIQUE` por local (V9), no con índices `IDX_` aparte.

### Índices recomendados y aún no creados
Antes este documento los listaba como existentes; **no hay ninguna migración que los cree** (ver `_roadmap.md`):

| Índice propuesto | Tabla.Campo | Propósito |
|---|---|---|
| IDX_sales_store_created_at | sales(store_id, created_at) | Historial y reportes diarios por local |
| IDX_movements_product_date | inventory_movements(product_id, created_at) | Kardex de producto |

## Migraciones de Base de Datos (Flyway)

Toda modificación al esquema físico (tablas, columnas, datos semilla, índices) **DEBE** gestionarse mediante scripts de Flyway.

- **Ubicación obligatoria**: `src/main/resources/db/migration/`
- **Nomenclatura**: `V<Versión>__<Descripcion_Breve>.sql` (ej. `V31__Customer_Credit.sql`). La siguiente libre es `V87`.
- **Inmutabilidad**: una migración ya aplicada **nunca** se modifica; la corrección va en una versión nueva.
- **Validación**: Hibernate usa `ddl-auto=validate` en dev y prod, por lo que cualquier discrepancia entre entidades y esquema falla el arranque. Solo el perfil `test` deja que Hibernate cree el esquema (`create-drop`, Flyway desactivado); los `V*MigrationSqlTest` ejecutan Flyway a mano contra su propia H2.
- **Compatibilidad H2**: las migraciones con datos deben ser seguras en H2 (perfil `dev`); H2 2.4.x falla al validar `CHECK … IN (…)` desde una conexión distinta a la que los creó.

Nota: el DDL detallado de las tablas de billing está en `modules/billing/spec.md`.

## Endurecimiento de facturación (V43–V44)

V43 agrega contexto fiscal (`environment`, `provider_name`, `provider_company_id`) a los documentos y solicitud/recepción recuperables (`outcome`, `provider_document_id`, `request_payload`, `response_payload`, `request_hash`) a `billing_document_number`. Los campos históricos desconocidos permanecen nulos; `completed` no demuestra aceptación.

V44 crea `billing_company_registration`, con reserva por local/entorno/proveedor, identidad fiscal, operación, estado y recepción de empresa. Restricciones únicas protegen la operación del local y la asociación de una misma empresa.

Las migraciones de facturación se renumeraron de V33–V39 a V38–V44 para ir después de las V33–V37 de `main`; la actualización desde la historia de `main` se probó en H2 (modo PostgreSQL). Ver [preproducción](modules/billing/preproduction.md).
## Bonos (V83)

`promotions`: `min_purchase`, `valid_until`, `blocked_dates`. `sales`: `voucher_name`, `voucher_min_purchase`. Todas anulables.

## V84: inicio de vigencia del bono

`promotions.valid_from` (`DATE`, nulo): primer día en que se recibe el bono.

## Tabla `payment_attempts` (módulo payments, V86)

`V86__Payment_Attempts.sql`. Sin `CHECK` (los valores se validan en la aplicación, por el bug de H2 2.4.x al validar `CHECK … IN (…)`). Reglas en `modules/payments/spec.md`.

| Columna | Detalle |
|---|---|
| `id` | BIGSERIAL PK |
| `reference` | VARCHAR(64) NOT NULL, única (`PLAN-{purposeId}-{aleatorio}`) |
| `purpose` / `purpose_id` | VARCHAR(30) / BIGINT NOT NULL; hoy `PLAN_REQUEST` + id de `plan_requests` (sin FK: el propósito es genérico) |
| `store_id` | BIGINT NOT NULL, FK → `stores(id)` |
| `amount_in_cents` / `currency` | BIGINT NOT NULL / VARCHAR(3) NOT NULL |
| `environment` | VARCHAR(10) NOT NULL (`SANDBOX`, `PRODUCTION`) |
| `status` | VARCHAR(15) NOT NULL (`PENDING`, `APPROVED`, `DECLINED`, `VOIDED`, `ERROR`, `MISMATCH`) |
| `provider_transaction_id` | VARCHAR(64) nulo, único (nulo = el usuario no inició el pago en Wompi) |
| `payment_method_type` / `status_message` | VARCHAR(30) / VARCHAR(255) nulos |
| `created_by` | VARCHAR(100) |
| `created_at`, `updated_at` | TIMESTAMP NOT NULL; `finalized_at` TIMESTAMP nulo |

Índices: `(purpose, purpose_id)` y `(status, updated_at)`.
