<!-- spec-version: 1.0 | last-updated: 2026-12-10 -->
# Módulo: Backoffice (Operadores de plataforma y embudo de registro)

## Dependencias
- **Requiere**: `users` (`UserFacade`), `stores` (`StoreFacade`) y `auth` (`AuthFacade`). `OnboardingStatsDao` consulta además las tablas `users` y `stores` directamente con SQL de solo lectura (excepción CQRS declarada, igual que `reports`).
- **Requerido por**: nadie.

## Bounded Context
Administración de las cuentas de operador de la plataforma (`SUPER_ADMIN`) y métricas del embudo de auto-registro. El resto del back office vive en sus módulos: `stores`, `legal`, `support`, `categories`, `billing` y `settings/parameters` exponen sus rutas bajo `/api/v1/backoffice/**`.

## Roles y Permisos
Todo el módulo es **solo `SUPER_ADMIN`** (`@PreAuthorize` a nivel de clase y regla `/api/v1/backoffice/**` en `SecurityConfig`).

## Reglas de Negocio
- **RN-BO-001 (Staff = SUPER_ADMIN sin local)**: las cuentas gestionadas aquí son siempre `SUPER_ADMIN` con `store_id = null`.
- **RN-BO-002 (Sin auto-bloqueo)**: no se puede desactivar ni eliminar la propia cuenta (reglas heredadas de `users`).
- **RN-BO-004 (Invitación)**: un operador nuevo nace con `email_verified = false` y no puede iniciar sesión hasta aceptar el enlace del correo (`/verify-email?token=…`, vence en 24 h), que lo deja activo y lo lleva al backoffice. Si el correo no sale, la creación se revierte. `BackofficeStaffDto.emailVerified = false` se muestra como «Invitación pendiente».
- **RN-BO-003 (Embudo)**: `pendingUsers` = administradores con correo sin verificar; `pendingStores` = locales pendientes de revisión; `approvedStoresLast30Days` y `rejectedStoresTotal` miden el resultado de la revisión.
- **RN-BO-005 (Alta de usuarios de local)**: el `SUPER_ADMIN` puede crear usuarios `ADMINISTRATOR`, `SUPERVISOR` o `SELLER` en un local existente. El local y el correo son obligatorios, aplica el tope de usuarios del plan y la cuenta nace verificada, igual que la que crea el administrador del local.
- **RN-BO-006 (Documento de identidad)**: opcional. Tipo (`CC`, `CE`, `TI`, `PA`, `PPT`, `NIT`) y número (3 a 20 letras, números o guiones) van juntos; no es único. El directorio permite buscar por número.

## API Endpoints
**Staff** (`/api/v1/backoffice/staff`)
- `GET /` — listado paginado. `GET /{id}` — detalle.
- `POST /` — invitar (`CreateBackofficeStaffCommand`): crea la cuenta con el correo sin verificar y envía el correo de invitación. `PUT /{id}` — actualizar.
- `POST /{id}/resend-invitation` — reenvía la invitación a un operador pendiente.
- `PATCH /{id}/status` — body `{ "active": true|false }`. `PATCH /{id}/password` — restablecer contraseña.
- `DELETE /{id}` — desactivar (borrado lógico).

**Usuarios de local** (`/api/v1/backoffice/users`)
- `POST /` — crear (`CreateUserCommand`). `404` si el local no existe; `400` por rol no permitido, datos repetidos o cupo del plan agotado.

**Onboarding** (`/api/v1/backoffice/onboarding`)
- `GET /pending-users` — administradores pendientes de verificar el correo (paginado).
- `GET /stats` — `OnboardingStatsDto { pendingUsers, pendingStores, approvedStoresLast30Days, rejectedStoresTotal }`.

### Actividad diaria (`/api/v1/backoffice/activity`, solo `SUPER_ADMIN`, solo lectura)

- `GET /?date=yyyy-MM-dd` — `BackofficeActivityDto`: lo vendido y devuelto en el día, por local y por persona, con el número de movimientos de cada una.
- `GET /stores/{storeId}/users/{userId}?date=yyyy-MM-dd` — lista de `BackofficeActivityEventDto` en orden de hora: ventas (con sus ítems), devoluciones, apertura, cierre, ingresos y salidas de caja, compras, movimientos de inventario hechos a mano (los que causan ventas, devoluciones y compras no se repiten), abonos de fiado, otros ingresos y gastos.
- El día va de 00:00 a 24:00 en la zona horaria del servidor (`America/Bogota` en la imagen de producción). Un usuario eliminado aparece con su nombre de usuario original.
- No incluye cambios de productos o precios (no tienen historial) ni la auditoría de clientes y cupos de fiado. Un movimiento de finanzas borrado deja de aparecer.

### Pagos en línea por revisar (`/api/v1/backoffice/payments`, solo `SUPER_ADMIN`, solo lectura)

- `GET /issues` — lista de `PaymentIssueDto { reference, transactionId, storeId, storeName, amount, environment, finalizedAt, reason, requestStatus }`, del más reciente al más antiguo y sin paginar (son casos excepcionales). `PaymentIssuesDao` lee `payment_attempts`, `plan_requests` y `stores` con SQL de solo lectura.
- Un pago activó su plan cuando la solicitud está `APPROVED` y su `payment_reference` es la transacción del pago. Aparecen los demás pagos `APPROVED` y todos los `MISMATCH`. `reason`: `AMOUNT_MISMATCH` (`amount` es lo que se pidió, no lo que reportó Wompi), `REQUEST_MISSING`, `REQUEST_NOT_APPROVED` (ver `requestStatus`) o `APPROVED_BY_ANOTHER_PAYMENT`.
- Se ve en `/backoffice/plans?tab=requests`, solo si hay casos. El reembolso se hace en el panel de Wompi. No se puede marcar un caso como resuelto: un pago ya reembolsado sigue en la lista.

## Modelo de Datos
Sin tablas propias (opera sobre `users` y `stores`; las lecturas consultan además tablas de otros módulos).

## Pendiente
- `BackofficeStaffServiceImpl` mapea a DTO dentro del servicio; falta un mapper en `internal/mappers/`.
- No hay tests de controlador ni de servicio.
- Nada impide desactivar o borrar al último `SUPER_ADMIN` (RN-USER-002 solo protege a `ADMINISTRATOR`).
