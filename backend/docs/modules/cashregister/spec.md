<!-- spec-version: 0.2 (decisiones cerradas, sin implementar) | last-updated: 2026-12-08 -->
# Módulo: Turnos de Caja (Cash Register)

> **Estado: propuesta, sin implementar.** Hoy el sistema no tiene caja como entidad: solo el reporte `GET /reports/cash-closing`, que suma ventas en efectivo por rango de fechas (ver `reports/spec.md`, RF-REP-006, y `_project.md`: "una sola caja por local"). Este documento define cómo pasar a **un turno de caja por vendedor**, con consolidado para el administrador.

Cada usuario que vende abre su propio turno (con fondo inicial), vende contra él y lo cierra contando el efectivo. El administrador ve cada turno y el consolidado del local.

## Dependencias
- **Requiere**: users (dueño del turno), stores (tenant), audit (diferencias y reaperturas)
- **Requerido por**: sales (toda venta se asocia a un turno), credit (los abonos en efectivo entran al turno de quien cobra), reports (el cierre de caja pasa a leer turnos)

## Reglas de Negocio

### RN-CAJ-001 — Un Turno Abierto por Usuario
- Un usuario tiene como máximo un turno `OPEN` a la vez (índice único parcial sobre `user_id` donde `status = 'OPEN'`). Dos vendedores del mismo local pueden tener turnos abiertos simultáneamente; cada uno es independiente.
- Abrir un turno exige fondo inicial `openingFloat >= 0` (puede ser 0).
- Abrir cuando ya hay uno abierto responde 409 con el turno existente (no crea otro).

### RN-CAJ-002 — Vender Exige Turno Abierto
- `POST /sales` y el cobro de abonos de fiado en efectivo exigen que quien opera tenga un turno `OPEN`; la venta queda con `cash_session_id` de ese turno. Sin turno, 409 `CashSessionRequired`.
- Aplica al flag de configuración `cash-register.required` (por local, por defecto `false` en la fase de transición): con `false` se comporta como hoy y `cash_session_id` queda nulo.
- Las ventas y abonos de un turno **no cambian de turno** una vez registrados. Una devolución se imputa al turno abierto de quien la procesa, no al de la venta original.

### RN-CAJ-003 — Efectivo Esperado del Turno
- `expectedCash = openingFloat + ventas CASH del turno + abonos de fiado CASH del turno − devoluciones pagadas en efectivo` (fase 1). En la fase 2 se suman además `+ ingresos manuales CASH − egresos manuales CASH`.
- Las ventas `CREDIT`, tarjeta, Nequi y transferencia **no** suman al efectivo esperado, pero sí aparecen en el total vendido por método.
- **Fase 1**: los ingresos y egresos manuales de `finance` **no** afectan el efectivo esperado del turno; el módulo `finance` no se toca.
- **Fase 2**: entrarán al turno si se registran con turno abierto y método `CASH` (requiere `cash_session_id` en `finance_movements`).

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
- Mientras un turno está `stale`, el usuario dueño puede cerrarlo pero no abrir uno nuevo hasta cerrarlo.

### RN-CAJ-007 — Consolidado del Local
- `GET /cash-sessions/summary` suma, para un rango, los turnos del local: total vendido por método, efectivo esperado, efectivo contado, diferencia neta y desglose por vendedor y por turno. Los turnos aún abiertos se incluyen con su `expectedCash` parcial, marcados `open`.
- Es una lectura CQRS con `JdbcClient` y SQL nativo (mismo patrón que `reports`), no carga entidades.

### RN-CAJ-008 — Concurrencia
- Los totales del turno **no se mantienen en una columna que se actualice por venta** (contención entre ventas y riesgo de pérdida de actualizaciones). Se calculan al cerrar y en los listados con `SUM` sobre `sales`/`credit_movements` filtrados por `cash_session_id`, y al cerrar se congelan.
- Abrir: el índice único parcial (RN-CAJ-001) resuelve la carrera de doble clic o doble pestaña; la violación se traduce a 409, no a 500.
- Cerrar: `UPDATE ... WHERE id = :id AND status = 'OPEN'` atómico; si afecta 0 filas, se relee y se responde idempotente (RN-CAJ-004). No usar `SELECT ... FOR UPDATE` + mutar la entidad (mismo motivo que `adjustStock`, ver `CLAUDE.md`).
- Una venta concurrente con el cierre del mismo turno: la venta valida el turno `OPEN` dentro de su transacción y el cierre congela con una consulta posterior al `UPDATE` de estado; una venta que no alcanzó a confirmar antes del cambio de estado falla con 409 `CashSessionClosed` y no queda en el cierre.

### RN-CAJ-009 — Migración de Datos Existentes
- Las ventas anteriores a la activación conservan `cash_session_id = NULL` y siguen contando en el reporte `cash-closing` por rango de fechas, que se mantiene como está (compatibilidad). No se genera ningún turno retroactivo.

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

### GET /api/v1/cash-sessions/summary
- **Permisos**: Admin, Supervisor
- **Query params**: `dateFrom`, `dateTo`
- **Response 200**: `CashSummaryDto { totalByPaymentMethod, expectedCash, countedCash, netDifference, sessions[] }` (RN-CAJ-007).

## Modelo de Datos (propuesto)

### Tabla: `cash_sessions` (`V57`, la siguiente versión libre; confirmar contra `main` y `develop` antes de fijarla)
| Campo | Tipo | Restricciones |
|---|---|---|
| id | BIGINT | PK, Auto-increment |
| store_id | BIGINT | FK → stores(id), NOT NULL |
| user_id | BIGINT | FK → users(id), NOT NULL |
| status | VARCHAR(10) | NOT NULL, `OPEN`/`CLOSED` |
| opening_float | DECIMAL(12,2) | NOT NULL, ≥ 0 |
| opened_at | TIMESTAMP | NOT NULL |
| closed_at | TIMESTAMP | NULL |
| closed_by_user_id | BIGINT | FK → users(id), NULL (distinto de `user_id` en cierre forzado) |
| expected_cash | DECIMAL(12,2) | NULL hasta cerrar |
| counted_cash | DECIMAL(12,2) | NULL hasta cerrar |
| difference | DECIMAL(12,2) | NULL hasta cerrar |
| note | VARCHAR(500) | NULL |

**Índices**: único parcial `(user_id) WHERE status = 'OPEN'`; `(store_id, opened_at)`; `(store_id, user_id, opened_at)`.

### Cambios en tablas existentes
- `sales.cash_session_id BIGINT NULL` FK → `cash_sessions(id)`, con índice.
- `credit_movements.cash_session_id BIGINT NULL` FK → `cash_sessions(id)`, solo para `PAYMENT` en efectivo.
- Ambas columnas son nulas para filas históricas (RN-CAJ-009).

> **Compatibilidad H2**: el índice único parcial no existe en H2 (perfil `dev`/`test`) con esta sintaxis. Resolverlo con una columna generada (`open_user_id = CASE WHEN status='OPEN' THEN user_id END`) con índice único, que funciona igual en PostgreSQL y H2. Validar con un `V57MigrationSqlTest` como los existentes.

## Estructura del Módulo
- Raíz pública: `CashRegisterFacade`, `CashSessionDto`, `CashSummaryDto`, `OpenCashSessionCommand`, `CloseCashSessionCommand`.
- `sales` y `credit` consumen **solo** `CashRegisterFacade` (p. ej. `requireOpenSessionId(userId)`); nunca el repositorio ni la entidad.
- Lectura del consolidado: `CashRegisterReadDao` con `JdbcClient` (patrón de `reports`).

## Frontend (propuesto)
- Antes de vender, el POS consulta `/current`; sin turno muestra "Abrir caja" con el fondo inicial. Con turno, muestra una barra con el efectivo esperado en vivo y el botón "Cerrar caja" (arqueo con diferencia).
- `/cash` (hoy solo `ADMINISTRATOR`): lista de turnos y consolidado; el vendedor ve solo su turno y su historial.
- Servicio `services/cashRegisterApi.js` sobre `http.js`; hook `useCashSession` con `useLoad`. Las rutas respetan `RequireRole` y `usePermissions`.

## Concurrencia y conectividad (alcance y límites)
- Muchas cajas vendiendo a la vez no se bloquean entre sí: cada venta toca solo el stock (atómico, ya garantizado) y su fila de venta.
- **El POS sigue siendo online-only** (el service worker no cachea). Un corte de internet detiene todas las cajas. Operación offline (cola local con claves de idempotencia, que `registerSale` ya soporta) queda **fuera de esta spec**; se evalúa como módulo aparte.
- Falta una prueba de carga con N vendedores simultáneos (ventas + cierres) antes de producción.

## Pruebas requeridas (RED primero)
- Un test por regla RN-CAJ-001..009, incluido: dos usuarios con turno abierto a la vez; doble `open` concurrente (uno 201, otro 409); `close` doble idempotente; venta concurrente con cierre; venta sin turno con el flag activo y apagado; aislamiento por local.
- Tests de preservación: `POST /sales` y `GET /reports/cash-closing` se comportan igual con el flag apagado (diff de respuesta contra la base).
- `V57MigrationSqlTest` sobre H2 propio.

## Pendientes y decisiones abiertas
1. ~~¿`SUPERVISOR` ve el consolidado o solo turnos?~~ Resuelto: el `SUPERVISOR` ve turnos y consolidado (RN-CAJ-005).
2. ~~¿Los egresos/ingresos manuales de `finance` entran al turno en esta fase?~~ Resuelto: fase 2 (RN-CAJ-003).
3. ~~¿Umbral de diferencia para exigir nota, y quién aprueba diferencias grandes?~~ Resuelto: fase 1, toda diferencia exige nota, sin aprobación (RN-CAJ-004).
4. ~~¿Se imputan las devoluciones al turno de quien las procesa o al de la venta original?~~ Resuelto: al turno abierto de quien las procesa (RN-CAJ-002); un turno cerrado nunca cambia.
5. ~~Activación por local (`cash-register.required`): ¿qué locales la activan primero?~~ Resuelto: apagado por defecto en todos; se activa por local, empezando por la tienda de pólvora (alto volumen). Lo configura `SUPER_ADMIN`.
6. ~~Operación offline~~ Resuelto: fuera de esta spec; se diseñará como módulo aparte.

Todas las decisiones abiertas están resueltas; la spec queda lista para revisión antes de implementar.
