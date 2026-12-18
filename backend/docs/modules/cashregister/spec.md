<!-- spec-version: 1.0 (fase 1 implementada) | last-updated: 2026-12-17 -->
# Módulo: Turnos de Caja (Cash Register)

> **Estado: fase 1 implementada (`V57`).** Antes el sistema no tenía caja como entidad: solo el reporte `GET /reports/cash-closing`, que suma ventas en efectivo por rango de fechas (`reports/spec.md`, RF-REP-006); ese reporte se conserva sin cambios. Este módulo añade **un turno de caja por usuario**, con consolidado para el administrador y el supervisor. Las entradas y salidas de efectivo del cajón (`V64`) también entran al arqueo (RN-CAJ-010); el modo offline está fuera de alcance.

Cada usuario que vende abre su propio turno (con fondo inicial), vende contra él y lo cierra contando el efectivo. El administrador ve cada turno y el consolidado del local.

## Dependencias
- **Requiere**: users (dueño del turno), stores (tenant), audit (diferencias y reaperturas)
- **Requerido por**: sales (toda venta se asocia a un turno), credit (los abonos en efectivo entran al turno de quien cobra), reports (el cierre de caja pasa a leer turnos)

## Reglas de Negocio

### RN-CAJ-001 — Un Turno Abierto por Usuario
- Un usuario tiene como máximo un turno `OPEN` a la vez (`cash_sessions.open_user_id` vale el `user_id` mientras el turno está abierto y `NULL` al cerrarlo, con restricción `UNIQUE`: es portable a PostgreSQL y H2, que no comparten índices parciales). Dos vendedores del mismo local pueden tener turnos abiertos simultáneamente; cada uno es independiente.
- Abrir un turno exige fondo inicial `openingFloat >= 0` (puede ser 0).
- Abrir cuando ya hay uno abierto responde 409 con el turno existente (no crea otro).

### RN-CAJ-002 — Vender Exige Turno Abierto
- `POST /sales` y el cobro de abonos de fiado en efectivo exigen que quien opera tenga un turno `OPEN`; la venta queda con `cash_session_id` de ese turno. Sin turno, 409 `CashSessionRequired`.
- Aplica al requisito por local `cash_register_settings.required` (por defecto `false`; lo cambia solo `SUPER_ADMIN` con `PUT /backoffice/stores/{storeId}/cash-register`). Con `false` se comporta como hoy: si el usuario tiene un turno abierto la venta se vincula a él, y si no, `cash_session_id` queda nulo.
- Solo los abonos de fiado en efectivo (`CASH`) exigen turno; los abonos por otro método no se vinculan. Una devolución exige turno solo si saca efectivo del cajón (`sale_returns.cash_refund > 0`).
- Las ventas y abonos de un turno **no cambian de turno** una vez registrados. Una devolución se imputa al turno abierto de quien la procesa, no al de la venta original. El efectivo que sale es `sale_returns.cash_refund`: el total devuelto en una venta `CASH`; en una venta a fiado, lo que el cliente ya había pagado de esa parte (total devuelto menos lo que bajó la deuda); en tarjeta, Nequi o transferencia, cero.

### RN-CAJ-003 — Efectivo Esperado del Turno
- `expectedCash = openingFloat + ventas CASH del turno + abonos de fiado CASH del turno − devoluciones pagadas en efectivo + entradas del cajón − salidas del cajón` (RN-CAJ-010).
- Las ventas `CREDIT`, tarjeta, Nequi y transferencia **no** suman al efectivo esperado, pero sí aparecen en el total vendido por método.
- Los movimientos de `finance` **no** afectan el efectivo esperado: el módulo `finance` no se toca.

### RN-CAJ-004 — Cierre y Arqueo
- Cerrar recibe `countedCash` (efectivo contado). El sistema calcula `difference = countedCash − expectedCash` y **congela** `expectedCash`, `countedCash`, `difference` y los totales por método en el turno. Un turno `CLOSED` no se edita.
- Cerrar un turno ya cerrado es idempotente: devuelve el cierre existente.
- Una diferencia distinta de cero se registra en `audit` (`CASH_SESSION`). Fase 1: cualquier diferencia distinta de cero exige `note` obligatoria (sin umbral configurable). No hay flujo de aprobación: la diferencia y su nota quedan en la auditoría y el `ADMINISTRATOR` las revisa. Umbral y aprobación quedan para una fase posterior.
- El cierre de un turno no bloquea las ventas de otros turnos del local.

### RN-CAJ-005 — Visibilidad por Rol
- `SELLER`: ve y opera solo **su** turno (abierto e historial propio). Un turno ajeno responde 404.
- `SUPERVISOR`: ve todos los turnos del local y también el consolidado (`/summary`); decisión aceptada.
- `ADMINISTRATOR`: ve todos los turnos y el consolidado del local (igual que el supervisor); además puede cerrar forzosamente un turno olvidado (RN-CAJ-006).
- `SUPER_ADMIN` no opera turnos (no tiene `store_id`).
- Todo es por local (`TenantContext.getStoreId()`); un turno de otro local responde como inexistente.

### RN-CAJ-006 — Turno Olvidado
- Un turno `OPEN` más antiguo que `cash-register.max-open-hours` (por defecto 24) aparece marcado como `stale` en los listados. El `ADMINISTRATOR` puede cerrarlo con `POST /cash-sessions/{id}/force-close`, indicando el efectivo contado y una nota obligatoria; queda `closed_by` distinto de `user_id` y se audita.
- Un turno `stale` sigue abierto y el dueño puede cerrarlo; mientras no lo cierre, abrir otro responde 409 con el aviso de que debe cerrarlo (ya hay uno abierto, RN-CAJ-001).
- **Aviso en el POS (solo frontend)**: si el turno del usuario se abrió un día anterior y hace 12 horas o más, el POS lo recuerda con un diálogo ("Cerrar caja" o "Seguir vendiendo") y la franja de caja queda en alerta hasta cerrarlo. No bloquea la venta. El umbral evita avisar a un turno nocturno que cruzó la medianoche y es independiente de `stale`.

### RN-CAJ-007 — Consolidado del Local
- `GET /cash-sessions/summary` suma, para un rango, los turnos del local: total vendido por método, efectivo esperado, efectivo contado, diferencia neta y desglose por vendedor y por turno. Los turnos aún abiertos se incluyen con su `expectedCash` parcial, marcados `open`.
- Es una lectura CQRS con `JdbcClient` y SQL nativo (mismo patrón que `reports`), no carga entidades.

### RN-CAJ-008 — Concurrencia
- Los totales del turno **no se mantienen en una columna que se actualice por venta** (contención entre ventas y riesgo de pérdida de actualizaciones). Se calculan al cerrar y en los listados con `SUM` sobre `sales`/`credit_movements` filtrados por `cash_session_id`, y al cerrar se congelan.
- Abrir: el índice único parcial (RN-CAJ-001) resuelve la carrera de doble clic o doble pestaña; la violación se traduce a 409, no a 500.
- Cerrar: `UPDATE ... SET status='CLOSED', open_user_id=NULL WHERE id = :id AND status = 'OPEN'` atómico; si afecta 0 filas, se relee y se responde idempotente (RN-CAJ-004). Los totales se calculan **después** de ese `UPDATE` y se congelan (`expected_cash`, `counted_cash`, `difference` y `cash_session_totals`). Una diferencia sin nota lanza la excepción y revierte todo el cierre: el turno sigue abierto. No usar `SELECT ... FOR UPDATE` + mutar la entidad (mismo motivo que `adjustStock`, ver `CLAUDE.md`).
- Venta contra cierre: toda venta, abono en efectivo o devolución en efectivo llama a `CashRegisterFacade.attachToOpenSession(userId)` dentro de su transacción. Eso ejecuta `UPDATE cash_sessions SET last_activity_at = now WHERE id = :id AND status = 'OPEN'`, que toma el bloqueo de la fila del turno hasta que la transacción termina. Un cierre simultáneo espera ese bloqueo y, al continuar, sus totales ya incluyen la venta; una venta que llega después del cierre ve 0 filas y falla con 409 `CashSessionClosed`, revirtiendo el stock. Como cada usuario tiene un solo turno abierto, el bloqueo solo serializa las operaciones de ese mismo cajero. Lo prueba `CashRegisterSalesIntegrationTest.closingWhileSalesKeepComingNeverLosesASaleFromTheFrozenCash`.

### RN-CAJ-009 — Migración de Datos Existentes
- Las ventas anteriores a la activación conservan `cash_session_id = NULL` y siguen contando en el reporte `cash-closing` por rango de fechas, que se mantiene como está (compatibilidad). No se genera ningún turno retroactivo.

### RN-CAJ-010 — Entradas y Salidas del Cajón (`V64`)
- El dueño de un turno abierto registra `IN` u `OUT` con valor > 0 y motivo obligatorio (hasta 200). Sin turno abierto, 409 `CashSessionRequired`. Una salida no puede superar el efectivo esperado del momento.
- Toma el mismo bloqueo de fila que una venta (RN-CAJ-008). No se editan ni borran: un error se corrige con el movimiento contrario.
- Viven en `cash_movements`. Cada **salida** (`OUT`) crea además, en la misma transacción, un egreso `EXPENSE` en `finance` (`FinanceFacade.recordCashWithdrawal`, efectivo, categoría opcional `category`, por defecto «Salida de caja»), enlazado por `finance_movements.cash_movement_id` (único: nunca se cuenta dos veces). Las **entradas** (`IN`) no crean ingreso: son sencillo/base, no ventas. Ese egreso no se edita ni se borra desde finanzas (la caja es la fuente). `V79` convirtió en egreso todas las salidas que ya existían.
- Endpoints: `POST /api/v1/cash-sessions/current/movements` `{ type, amount, reason, category? }` (201, `CashSessionDto` con `cashIn`/`cashOut`) y `GET /api/v1/cash-sessions/{id}/movements` (misma visibilidad que el detalle del turno).

### RN-CAJ-011 — Tirilla de Cierre
- Al cerrar un turno (propio o forzado) el POS imprime una tirilla de 80 mm con: encabezado del local, caja, cajero, apertura y cierre (y quién cerró si no fue el cajero); **base** (fondo inicial); **efectivo recibido** (ventas en efectivo + abonos en efectivo − devoluciones en efectivo + entradas con su motivo); **transferencias y otros medios** (una línea por método con cuántas ventas lo usaron y su monto; el fiado aparte, informativo); **gastos** (cada salida del cajón con su motivo); en grande el **efectivo a entregar** (`expectedCash` = base + efectivo recibido − gastos); y el arqueo (contado, faltante/sobrante y nota). Se reimprime desde los turnos de caja.
- Los gastos son las salidas de `cash_movements` (RN-CAJ-010); también aparecen como egreso en `finance`.
- Un turno cerrado toma los montos por método congelados al cierre; la cantidad de ventas por método y el desglose del efectivo se calculan sobre las ventas del turno.
- Los abonos de fiado por transferencia no se ligan al turno (solo los de efectivo), así que no aparecen en la tirilla.

## API Endpoints

Base: `/api/v1/cash-sessions`

### POST /api/v1/cash-sessions/open
- **Permisos**: Admin, Supervisor, Vendedor
- **Request**: `{ "openingFloat": 50000.00 }`
- **Response 201**: `CashSessionDto`
- **Errores**: 400 (fondo negativo), 409 (ya tiene uno abierto, o abierto vencido: RN-CAJ-006)

### GET /api/v1/cash-sessions/current
- **Permisos**: Admin, Supervisor, Vendedor. Turno abierto del usuario con totales parciales (`expectedCash` en vivo). 404 si no tiene.

### POST /api/v1/cash-sessions/{id}/close
- **Permisos**: dueño del turno
- **Request**: `{ "countedCash": 183500.00, "note": "Faltaron 2.000 de un vuelto" }`
- **Response 200**: `CashSessionDto` cerrado, con `difference`.
- **Errores**: 400 (monto negativo; nota ausente si hay diferencia), 404.

### POST /api/v1/cash-sessions/{id}/force-close
- **Permisos**: Admin. Mismo cuerpo que `close`, `note` obligatoria. RN-CAJ-006.

### GET /api/v1/cash-sessions
- **Permisos**: Admin, Supervisor (todos); Vendedor (solo propios)
- **Query params**: `dateFrom`, `dateTo`, `userId`, `status` (`OPEN`/`CLOSED`), `page`, `size`
- **Response 200**: página de `CashSessionDto`, del más reciente al más antiguo.

### GET /api/v1/cash-sessions/{id}
- **Permisos**: dueño, Admin, Supervisor. Detalle con totales por método y conteo de ventas.

### GET /api/v1/cash-sessions/{id}/closing-report
- **Permisos**: los tres roles de venta, con la misma visibilidad del detalle (un vendedor solo ve los suyos; otro turno responde 404).
- **Response 200**: `CashClosingReportDto` con lo que imprime la tirilla de cierre (RN-CAJ-011): `openingFloat`, `cashSales`, `cashCreditPayments`, `cashRefunds`, `cashIn`, `cashOut`, `expectedCash`, `countedCash`, `difference`, `note`, `salesCount`, `creditSales`, `nonCashPayments[] { method, count, amount }` (de mayor a menor) y `movements[]` (del más antiguo al más reciente).

### GET /api/v1/cash-sessions/summary
- **Permisos**: Admin, Supervisor
- **Query params**: `dateFrom`, `dateTo`
- **Response 200**: `CashSummaryDto { totalByPaymentMethod, expectedCash, countedCash, netDifference, sessions[] }` (RN-CAJ-007).

### GET /api/v1/cash-sessions/access
- **Permisos**: Admin, Supervisor, Vendedor. `{ "required": boolean }` de la tienda actual.

### GET / PUT /api/v1/backoffice/stores/{storeId}/cash-register
- **Permisos**: solo `SUPER_ADMIN`. `PUT` recibe `{ "required": true }` (el campo es obligatorio: si falta responde 400 y no apaga el requisito por accidente). Responde `{ "required": boolean }`.

## Modelo de Datos

### Tabla: `cash_sessions` (`V57`)
| Campo | Tipo | Restricciones |
|---|---|---|
| id | BIGINT | PK, Auto-increment |
| store_id | BIGINT | FK → stores(id), NOT NULL |
| user_id | BIGINT | FK → users(id), NOT NULL |
| status | VARCHAR(10) | NOT NULL, `OPEN`/`CLOSED` |
| open_user_id | BIGINT | `user_id` mientras está abierta, `NULL` al cerrar; `UNIQUE` (`UK_cash_sessions_open_user`) |
| opening_float | DECIMAL(12,2) | NOT NULL |
| opened_at | TIMESTAMP | NOT NULL |
| last_activity_at | TIMESTAMP | NOT NULL; la actualiza cada venta/abono/devolución en efectivo (RN-CAJ-008) |
| closed_at / closed_by_user_id | TIMESTAMP / BIGINT | NULL hasta cerrar; `closed_by_user_id` distinto de `user_id` en un cierre forzado |
| expected_cash, counted_cash, difference | DECIMAL(12,2) | NULL hasta cerrar |
| note | VARCHAR(500) | NULL |

**Índices**: `(store_id, opened_at)` y `(store_id, user_id, opened_at)`.

### Otras tablas y columnas (`V57`)
- `cash_session_totals(session_id, payment_method, amount)`: total vendido por método, congelado al cerrar (PK compuesta).
- `cash_register_settings(store_id PK, required, updated_at)`: requisito por local, `FALSE` por defecto.
- `sales.cash_session_id`, `credit_movements.cash_session_id` (solo abonos en efectivo) y `sale_returns.cash_session_id` + `sale_returns.cash_refund` (efectivo devuelto, por defecto 0). Todas nulas en las filas anteriores a `V57` (RN-CAJ-009).

## Estructura del Módulo
- Raíz pública: `CashRegisterFacade`, `CashSessionDto`, `CashSummaryDto`, `OpenCashSessionCommand`, `CloseCashSessionCommand`.
- `sales` y `credit` consumen **solo** `CashRegisterFacade` (p. ej. `requireOpenSessionId(userId)`); nunca el repositorio ni la entidad.
- Lectura de turnos y consolidado: `CashRegisterReadDao` con `JdbcClient` y SQL nativo (patrón de `reports`). El consolidado lista hasta 5000 turnos del rango.

## Frontend
- `/cash` la ven los tres roles de venta: "Mi caja" (abrir con fondo inicial, ver lo que va y cerrar con el arqueo), los turnos del período y, para administrador y supervisor, el consolidado; el administrador además conserva el cierre por período de `reports` y puede cerrar turnos ajenos. El POS muestra una franja con el estado de la caja y un botón para abrirla. Al cobrar sin turno abierto, el POS pide abrirlo antes de registrar la venta; si la tienda no lo exige, ofrece además **Vender sin caja**.
- `SUPER_ADMIN` activa la caja obligatoria por tienda desde la lista de locales del back office (`CashRegisterModal`).
- Servicio `services/cashRegisterApi.js`, hook `hooks/useCashSession.js` (sobre `useLoad`) y utilidades con tests en `utils/cashSession.js`.
- La tirilla de cierre la arma `utils/printCashClosing.js` (reusa `printHtml` y el encabezado de `utils/printTicket.js`). `CloseCashModal` la imprime al cerrar; si no sale, avisa sin deshacer el cierre, y `CashSessionsList` ofrece **Imprimir cierre** en los turnos cerrados.

## Concurrencia y conectividad (alcance y límites)
- Muchas cajas vendiendo a la vez no se bloquean entre sí: cada venta toca solo el stock (atómico, ya garantizado) y su fila de venta.
- **El POS sigue siendo online-only** (el service worker no cachea). Un corte de internet detiene todas las cajas. Operación offline (cola local con claves de idempotencia, que `registerSale` ya soporta) queda **fuera de esta spec**; se evalúa como módulo aparte.
- Falta una prueba de carga con N vendedores simultáneos (ventas + cierres) antes de producción.

## Pruebas requeridas (RED primero)
- Un test por regla RN-CAJ-001..009, incluido: dos usuarios con turno abierto a la vez; doble `open` concurrente (uno 201, otro 409); `close` doble idempotente; venta concurrente con cierre; venta sin turno con el flag activo y apagado; aislamiento por local.
- Hecho: `V57MigrationSqlTest`, `CashRegisterServiceIntegrationTest`, `CashRegisterSalesIntegrationTest` (incluye la carrera venta contra cierre y la venta sin requisito, que queda como antes) y `CashRegisterAccessTest`.
- Falta: una prueba de carga con varios vendedores simultáneos sobre PostgreSQL real (los tests corren sobre H2).

## Pendientes y decisiones abiertas
1. ~~¿`SUPERVISOR` ve el consolidado o solo turnos?~~ Resuelto: el `SUPERVISOR` ve turnos y consolidado (RN-CAJ-005).
2. ~~¿Los egresos/ingresos manuales de `finance` entran al turno en esta fase?~~ Resuelto: fase 2 (RN-CAJ-003).
3. ~~¿Umbral de diferencia para exigir nota, y quién aprueba diferencias grandes?~~ Resuelto: fase 1, toda diferencia exige nota, sin aprobación (RN-CAJ-004).
4. ~~¿Se imputan las devoluciones al turno de quien las procesa o al de la venta original?~~ Resuelto: al turno abierto de quien las procesa (RN-CAJ-002); un turno cerrado nunca cambia.
5. ~~Activación por local (`cash-register.required`): ¿qué locales la activan primero?~~ Resuelto: apagado por defecto en todos; se activa por local, empezando por la tienda de pólvora (alto volumen). Lo configura `SUPER_ADMIN`.
6. ~~Operación offline~~ Resuelto: fuera de esta spec; se diseñará como módulo aparte.

Todas las decisiones abiertas están resueltas; la spec queda lista para revisión antes de implementar.
