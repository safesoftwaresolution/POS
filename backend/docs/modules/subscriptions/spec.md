<!-- spec-version: 1.6 | last-updated: 2026-12-04 -->
# Módulo: Suscripciones (Subscriptions)

Cada local (sucursal) tiene una sola suscripción propia. Un local nuevo arranca con una prueba; si el período vence sin pago tiene unos días de gracia y después queda en solo lectura. El plan vigente sigue siendo `stores.plan_code` y solo lo cambia `StoreFacade.changePlan`. Este spec cubre lo entregado en las tareas T1 a T4 de FEAT-033 (`odd/tasks/store-subscriptions.md`) y el pago en línea de las solicitudes de plan con Wompi (T2 de FEAT-041, `odd/tasks/wompi-plan-payments.md`: RN-SUB-016 a RN-SUB-018).

## Dependencias
- **Requiere**: `stores` (`StoreFacade.getById` para el nombre y el plan del local, `StoreFacade.listPlans` para el nombre y los precios del plan solicitado, `StoreFacade.changePlan` al aprobar), `notifications` (`NotificationFacade.createNotification` al aprobar o rechazar), `payments` (solo `PaymentFacade` y `PaymentApprovedEvent`: iniciar y confirmar el pago en línea de una solicitud, RN-SUB-016 a RN-SUB-018) y `config.tenant.TenantContext` (el local de la sesión).
- **Requerido por**: `stores` no lo conoce: publica `StoreApprovedEvent` y este módulo lo escucha. El filtro de seguridad (`JwtAuthenticationFilter`, T3) usa `SubscriptionFacade.isReadOnly`.
- **Datos propios**: `store_subscriptions`, `subscription_events`, `plan_requests` (V50; `payment_channel` en V87).

## Reglas de Negocio

### RN-SUB-001 — Una suscripción por local
La clave de `store_subscriptions` es el `store_id`: un local no puede tener dos. Los límites del plan (`BASIC`, `STANDARD`, `PRO`) no cambian al empezar la prueba.

### RN-SUB-002 — Prueba al aprobar
`StoreServiceImpl.changeStatus` publica `StoreApprovedEvent(storeId, storeName)` cuando la transición es `PENDING_VERIFICATION` → `ACTIVE` o `REJECTED` → `ACTIVE` directo (otra forma de aprobar; el correo de aprobación sigue siendo solo para la primera) y en ninguna otra. El módulo lo escucha con un `@EventListener` **síncrono**, dentro de la transacción de la aprobación: si falla, la aprobación se revierte. Crea una suscripción `TRIAL` que empieza en el instante de la aprobación y dura exactamente `subscriptions.trial-days` días (por defecto 8): el fin se calcula desde ese mismo instante, con una sola lectura del reloj, más un evento `TRIAL_STARTED`. Si el local ya tiene suscripción (por ejemplo una cortesía) no hace nada. Reactivar un local suspendido o aprobar dos veces no abre otra prueba.

### RN-SUB-003 — Estado efectivo (no se guarda)
Se calcula en cada lectura con un `java.time.Clock` inyectable (`Clock.systemDefaultZone()` por defecto; los tests usan `Clock.fixed`), sin ningún job que lo escriba. Sea `fin` = `current_period_end` y `gracia` = `subscriptions.grace-days` (por defecto 3):

| Condición | Estado |
|---|---|
| sin fin (cortesía) | `ACTIVE` |
| ahora < fin y `kind = TRIAL` | `TRIALING` |
| ahora < fin y `kind` ≠ `TRIAL` | `ACTIVE` |
| fin ≤ ahora < fin + gracia | `PAST_DUE` (todo funciona, con avisos) |
| ahora ≥ fin + gracia | `READ_ONLY` |

`graceEndsAt` = fin + gracia; es nulo cuando no hay fin. Los días de prueba y de gracia no pueden ser negativos (el arranque falla).

### RN-SUB-004 — Locales sin suscripción
Un local sin fila (por ejemplo uno `PENDING_VERIFICATION` o `REJECTED`) no está restringido: `isReadOnly` devuelve `false` y deja un aviso (WARN) en el log. `GET /subscriptions/me` responde 404.

### RN-SUB-005 — Locales que ya existen (V50)
La migración crea una suscripción `COURTESY` sin fin, y un evento `BACKFILLED`, para cada local `ACTIVE`, `SUSPENDED` o `INACTIVE`. Los `PENDING_VERIFICATION` y `REJECTED` no reciben nada: la prueba se abre cuando se aprueben.

### RN-SUB-006 — Historial
Todo cambio de una suscripción escribe una fila en `subscription_events` (solo inserción) en la misma transacción: `BACKFILLED`, `TRIAL_STARTED`, `PLAN_REQUESTED`, `REQUEST_CANCELED`, `REQUEST_APPROVED`, `REQUEST_REJECTED`, `PERIOD_SET`, `PAYMENT_UNAPPLIED` (RN-SUB-018), con actor (`performed_by`: el usuario autenticado, `wompi` si lo hizo un pago en línea, o `system`) y detalle. Los de T1 son `BACKFILLED` y `TRIAL_STARTED`; los de T2 se describen en RN-SUB-008 a RN-SUB-012. El detalle se recorta a 500 caracteres.

### RN-SUB-007 — Purga del local
`StorePurgeDao.purge` borra `plan_requests`, `subscription_events` y `store_subscriptions` del local antes de borrar el local.

### RN-SUB-008 — Solicitar un plan
`POST /subscriptions/me/requests` con `{ "planCode", "billingCycle": "MONTHLY"|"YEARLY" }`, solo `ADMINISTRATOR`, para el local de `TenantContext` (sin local: 404, nunca un local por defecto; local sin suscripción: 404). El plan debe existir (400 "Plan inválido") y tener precio para el ciclo (400 "Este plan aún no tiene precio para ese período"); el monto se copia a la solicitud y no cambia aunque el precio cambie después. Un local tiene como máximo una solicitud `PENDING` (409). Cuerpo ausente, ciclo desconocido o campos vacíos: 400. Escribe `PLAN_REQUESTED`. Queda con `paymentChannel = SUPPORT`: es el camino de quien no quiere pagar en línea y espera que el equipo lo contacte (para pagar en línea en un paso, RN-SUB-019).

### RN-SUB-009 — Cancelar
`DELETE /subscriptions/me/requests/{id}` (204): la solicitud pasa a `CANCELED` con `reviewed_by` = quien cancela y `reviewed_at` = ahora. La solicitud se busca por id **y** local: una de otro local o inexistente es 404; si ya no está `PENDING`, 409. Escribe `REQUEST_CANCELED`.

### RN-SUB-010 — Aprobar
`POST /backoffice/plan-requests/{id}/approve` con `{ "paymentReference" }` (obligatoria, sin espacios sobrantes, máx. 200). Todo en **una** transacción: `StoreFacade.changePlan(storeId, planCode)`; la suscripción pasa a `PAID` con un período nuevo; la solicitud pasa a `APPROVED` con revisor, hora y referencia; se escribe `REQUEST_APPROVED` (plan, ciclo, monto, fin del período y referencia) y se crea la notificación `PLAN_REQUEST_APPROVED` al local (`linkPath` `/plan`). Si la referencia ya la usó otra solicitud aprobada, el evento lleva además la marca de RN-SUB-015 (la aprobación sigue permitida). Se reinician `last_notified_state` y `last_notified_period_end` para que el job de avisos vuelva a avisar en el período nuevo.

Aritmética del período, con **una sola lectura** del reloj (`ahora`): `inicio` = fin del período vigente si todavía es posterior a `ahora` (pagar antes no pierde días, también durante la prueba); si no, `ahora` (vencido, o cortesía sin fin). `fin` = `inicio` + 1 mes calendario (`MONTHLY`) o + 1 año calendario (`YEARLY`); `plusMonths`/`plusYears` ajustan al último día válido (31 de enero + 1 mes = 28 de febrero; 29 de febrero de 2028 + 1 año = 28 de febrero de 2029). Una renovación encadenada parte del fin ya ajustado, no del día original.

### RN-SUB-011 — Rechazar
`POST /backoffice/plan-requests/{id}/reject` con `{ "reason" }` (obligatorio, máx. 500): la solicitud pasa a `REJECTED` con revisor, hora y motivo; escribe `REQUEST_REJECTED` y notifica `PLAN_REQUEST_REJECTED` al local con el motivo (`linkPath` `/plan`; el mensaje se recorta a 500 caracteres). No cambia el plan ni el período. Aprobar o rechazar algo que no está `PENDING`: 409; id desconocido: 404.

### RN-SUB-020 — Una solicitud que se paga en línea no se revisa a mano
Una solicitud `PENDING` con `paymentChannel = ONLINE` es un pago sin terminar o rechazado por Wompi: no entró dinero y el `SUPER_ADMIN` no tiene nada que aprobar. Aprobarla o rechazarla a mano responde 409; solo la aprueba el pago confirmado (RN-SUB-018). Sigue `PENDING` hasta que el local pague o la cancele: no se cancela sola con un pago rechazado porque Wompi permite reintentar ese mismo pago y una aprobación posterior se perdería. En `/backoffice/plan-requests` el filtro inicial "Por aprobar" muestra solo las `SUPPORT`; las `ONLINE` están en "Pagos en línea sin terminar", sin acciones y con el estado "Sin pagar". Un pago aprobado que no activó el plan sale en "Pagos en línea por revisar".

### RN-SUB-012 — Fijar el período a mano
`PUT /backoffice/stores/{storeId}/subscription` con `{ "currentPeriodEnd": "2027-01-31" | null, "reason" }` (motivo obligatorio, máx. 500). Con fecha: `PAID`, inicio = ahora, fin = esa fecha a las 23:59:59. Con `null`: `COURTESY` sin fin (inicio = ahora). Reinicia `last_notified_*`. No cambia el plan ni toca la solicitud pendiente. Si el local existe y no tiene suscripción, la crea; un local desconocido es 404. Escribe `PERIOD_SET` con el estado anterior, el nuevo y el motivo. `GET` en la misma ruta devuelve la suscripción (404 si no tiene).

### RN-SUB-013 — Bloqueo por local (concurrencia)
Crear, cancelar, aprobar, rechazar y fijar el período toman primero el bloqueo de escritura de la fila `store_subscriptions` del local (`StoreSubscriptionRepository.findByIdForUpdate`, `PESSIMISTIC_WRITE`), antes de leer o cambiar otra cosa, y recién entonces leen la solicitud: así dos operaciones sobre el mismo local corren una detrás de otra y la segunda ve el estado ya confirmado. Para aprobar y rechazar, el local se obtiene con una consulta escalar (`findStoreIdById`, no carga la entidad) para no trabajar con una copia leída antes del bloqueo. Resultado: dos aprobaciones simultáneas de la misma solicitud, una aprobación y un rechazo, o dos creaciones del mismo local dan exactamente un éxito y un 409; solo se abre un período. Lo prueba `PlanRequestConcurrencyTest` con hilos reales contra la base. No se reimplementa con `SELECT … FOR UPDATE` sobre una entidad ya cargada en la transacción (Hibernate devolvería la instancia vieja). Crear la suscripción que falta con `PUT` no tiene fila que bloquear: dos `PUT` simultáneos sobre un local sin fila dejan uno con 409 por la clave primaria.

### RN-SUB-014 — Tiempo
Toda marca de tiempo (`created_at`, `reviewed_at`, inicio y fin del período, `created_at` del evento) sale de `SubscriptionPolicy.now()` (el `Clock` inyectado), nunca de `LocalDateTime.now()` ni del `@PrePersist` de las entidades (que solo es un respaldo).

### RN-SUB-015 — Aviso de referencia de pago repetida
La referencia del pago es texto libre y obligatoria (RN-SUB-010), y nada la valida contra las demás. Para no aprobar dos veces con el mismo pago, el back office **avisa** cuando la referencia ya la usó otra solicitud aprobada. Es un aviso, no un bloqueo: no agrega validaciones y aprobar con una referencia repetida sigue permitido (a veces un mismo pago cubre varias solicitudes).

- **Coincidencia**: solicitudes en estado `APPROVED` (de cualquier local) cuyo `payment_reference` es igual a la dada **sin distinguir mayúsculas y sin espacios al inicio ni al final**; la comparación es `lower(trim(columna)) = lower(trim(:referencia))` en `PlanRequestRepository` (`findApprovedByReference` y `countApprovedByReference`, ambas en `PLATFORM_WIDE` de `TenantScopedRepositoriesTest`). Sin índice ni migración: la tabla es pequeña. Las `PENDING`, `REJECTED` y `CANCELED` no cuentan.
- **Consulta**: `GET /backoffice/plan-requests/reference-matches?reference=X` (`SUPER_ADMIN`; `SubscriptionFacade.listReferenceMatches`, solo lectura) devuelve hasta 10 coincidencias, la aprobación más reciente primero (`reviewed_at` y `id` descendentes), con `requestId`, `storeId`, `storeName`, `planCode`, `planName` (resueltos con `StoreFacade`, como `PlanRequestMapper`; el nombre del plan es el código si ya no está en el catálogo), `billingCycle` y `reviewedAt` (la hora de la aprobación). Sin coincidencias: `[]`. `reference` ausente o en blanco: 400 "La referencia del pago es obligatoria".
- **Marca en el evento**: `approveRequest` cuenta las otras solicitudes aprobadas con la misma referencia normalizada **después** de tomar el bloqueo del local (el orden de bloqueo no cambia) y antes de modificar la solicitud (sigue `PENDING`, así que nunca se cuenta a sí misma). Si hay al menos una, el `detail` del evento `REQUEST_APPROVED` termina en ` | referencia repetida (n)` con `n` = cuántas coinciden (el detalle sigue recortado a 500 caracteres). La aprobación, la aritmética del período, el cambio de plan y la notificación no cambian. Como el bloqueo es por local, dos aprobaciones simultáneas de locales distintos con la misma referencia pueden no verse entre sí: es un aviso, no una garantía.
- **Pantalla** (`PlanRequestsBento`, modal de aprobar): al pulsar "Confirmar aprobación" primero consulta la referencia (recortada); sin coincidencias aprueba como siempre. Con coincidencias **no aprueba**: muestra dentro del modal un aviso con una línea por coincidencia (local · plan y ciclo · fecha de aprobación) y el botón pasa a "Aprobar de todos modos", cuya pulsación aprueba con la misma referencia. Editar la referencia o cancelar borra el aviso; si la consulta falla, el error se muestra en el modal y no se aprueba. El modal de rechazar no cambia.

### RN-SUB-016 — Pagar la solicitud en línea (iniciar)
`POST /subscriptions/me/requests/{id}/checkout`, solo `ADMINISTRATOR`, para el local de `TenantContext`. La solicitud se busca por id **y** local con las mismas reglas que cancelar (RN-SUB-009): sin local, de otro local o inexistente es 404; si ya no está `PENDING`, 409. Después pide `PaymentFacade.createCheckout` con propósito `PLAN_REQUEST`, `purposeId` = id de la solicitud, el local, el `amount` de la solicitud y el actor como `createdBy`, y responde 201 `{ reference, checkoutUrl, amountInCents, currency: "COP" }` (`CheckoutDto` de `payments`; el navegador va a `checkoutUrl`). Wompi deshabilitado: 409 "Los pagos en línea no están disponibles"; ya hay un pago en proceso de la solicitud: 409 "Ya hay un pago en proceso para esta solicitud" (ambos de `payments`, ver su spec). No aprueba nada ni toma el bloqueo del local. **Se permite con el local en solo lectura**: `/subscriptions/me` está en la lista permitida de `JwtAuthenticationFilter`, y un local vencido tiene que poder pagar (lo prueba `PlanPaymentReadOnlyIntegrationTest` con un JWT real).

### RN-SUB-019 — Pagar un plan en línea en un solo paso
`POST /subscriptions/me/checkout` con el mismo cuerpo y las mismas reglas que solicitar un plan (RN-SUB-008), solo `ADMINISTRATOR`. En **una transacción** crea la solicitud con `paymentChannel = ONLINE` e inicia su pago (RN-SUB-016), y responde el mismo 201 `CheckoutDto`. Si el pago no se puede iniciar (por ejemplo, Wompi deshabilitado, 409) no queda ninguna solicitud. Con otra solicitud `PENDING` responde 409 y no la reemplaza: podría haber una pestaña de Wompi abierta pagándola.

`paymentChannel` (`ONLINE` o `SUPPORT`) guarda lo que el local eligió al crear la solicitud y no cambia, aunque una solicitud `SUPPORT` se pague después en línea. En "Mi plan" el local elige el período y una de dos opciones separadas: "Pagar en línea" (solo si `onlinePaymentAvailable` y el precio es mayor que cero) o "Pagar con ayuda de soporte". Una pendiente `ONLINE` se muestra como "Tienes un pago sin terminar" y una `SUPPORT` como "Solicitud enviada a soporte". El back office muestra la columna "Pago" ("En línea" / "Con soporte"): una `ONLINE` pendiente es un pago sin terminar, no una petición de contacto.

### RN-SUB-017 — Volver de Wompi (confirmar)
`POST /subscriptions/me/payments/sync` con `{ "transactionId" }` (obligatorio: vacío o ausente, 400; el formato lo valida `payments`, 400), solo `ADMINISTRATOR`. Llama `PaymentFacade.syncTransaction(storeId, transactionId)` **sin transacción abierta** (el método del servicio es `NOT_SUPPORTED`: la consulta HTTP a Wompi no retiene una conexión) y responde 200 `PlanPaymentSyncDto` `{ reference, status, statusMessage, planRequestStatus, paymentApplied }`: `status` es el del pago según Wompi (`PENDING`, `APPROVED`, `DECLINED`, `VOIDED`, `ERROR`, `MISMATCH`) y `planRequestStatus` el estado **actual** de la solicitud, leído después de aplicar el pago (`APPROVED` si el pago la aprobó). Una transacción que no es de un pago del local: 404; Wompi deshabilitado: 409; Wompi caído o respuesta inválida: 502 "No se pudo consultar el pago en Wompi". La redirección por sí sola nunca aprueba nada. `paymentApplied` es `true` solo si ESTE pago aprobó la solicitud (su transacción es la `paymentReference` guardada): un pago aprobado de una solicitud cancelada, o ya pagada por otro pago, responde `false` y "Mi plan" pide escribir a soporte con la referencia en vez de anunciar el plan activo.

### RN-SUB-018 — Aprobación por pago (actor `wompi`) y `PAYMENT_UNAPPLIED`
`PaymentApprovedListener` escucha `PaymentApprovedEvent` con un `@EventListener` **síncrono** (corre dentro de la transacción que marca el intento `APPROVED`: el intento y la aprobación del plan se confirman juntos o ninguno) y, si el propósito es `PLAN_REQUEST`, llama `SubscriptionServiceImpl.approveByPayment`.

- **Un solo camino de aprobación**: la aprobación manual (RN-SUB-010) y la de pago comparten `approve(...)` (aritmética del período de RN-SUB-010, cambio de plan, `REQUEST_APPROVED`, notificación y reinicio de avisos). Solo cambian el actor y la referencia: `paymentReference` = id de la transacción en Wompi (`providerTransactionId`).
- **Actor `wompi`**: en `plan_requests.reviewed_by`, en `subscription_events.performed_by` y en la auditoría `PLAN_CHANGED` del local (`store_status_audit.performed_by`). Un webhook es público: su `SecurityContext` trae el token anónimo de Spring (`anonymousUser`), así que el actor se pasa de forma explícita, sin fabricar una autenticación: `StoreFacade.changePlan(storeId, planCode, "wompi")` (la sobrecarga nueva; el `changePlan` de dos argumentos sigue tomando el actor del contexto). La aprobación manual sigue registrando al `SUPER_ADMIN` autenticado.
- **Bloqueo**: igual que RN-SUB-013 (primero la fila `store_subscriptions` del local del evento, después la solicitud). Como el intento ya está bloqueado por `payments` desde antes, el webhook y `POST …/payments/sync` del mismo pago al mismo tiempo se ordenan por el intento, y la aprobación manual por el bloqueo del local: un mismo pago nunca abre dos períodos (`PlanPaymentIntegrationTest`, con hilos reales).
- **Pago que no se puede aplicar**: si el local no tiene suscripción, ahora es una sucursal (usa el plan del local principal), la solicitud no existe, es de otro local, ya no está `PENDING` (aprobada a mano, cancelada o rechazada) o su monto en centavos (`amount × 100`) no coincide con el del pago, **no** se aprueba, **no** se lanza excepción (revertiría el pago y Wompi reintentaría para siempre; el webhook sigue respondiendo 200) y se escribe el evento `PAYMENT_UNAPPLIED` con actor `wompi` y detalle `Pago aprobado no aplicado. Referencia …, transacción …, solicitud …. Motivo: …`, más un log ERROR. No abre período ni cambia el plan. Es una señal para un reembolso o ajuste manual (los reembolsos se hacen a mano en el panel de Wompi); el `SUPER_ADMIN` ve estos pagos en `/backoffice/plan-requests` (`GET /api/v1/backoffice/payments/issues`, módulo `backoffice`).
- `StoreSubscriptionDto.onlinePaymentAvailable` = `PaymentFacade.isOnlinePaymentEnabled()` (`payments.wompi.enabled`): la pantalla "Mi plan" muestra "Pagar en línea" solo si es `true`. Campo nuevo; no rompe a los consumidores.

## Contrato público (`SubscriptionFacade`)

| Método | Descripción |
|---|---|
| `List<StoreSubscriptionDto> listAll()` | Back office: todas las suscripciones con su solicitud pendiente, la que vence primero primero |
| `Optional<StoreSubscriptionDto> findForStore(Long storeId)` | Suscripción del local con su estado efectivo y su solicitud pendiente |
| `StoreSubscriptionDto getMine()` | La del local de `TenantContext`; `EntityNotFoundException` (404) sin local en contexto o sin suscripción |
| `boolean isReadOnly(Long storeId)` | `true` solo si el estado efectivo es `READ_ONLY`; una sola lectura por clave primaria, sin cargas perezosas (pensado para el filtro, en cada petición no GET) |
| `PlanRequestDto requestPlan(CreatePlanRequestCommand)` | RN-SUB-008 |
| `void cancelRequest(Long requestId)` | RN-SUB-009 |
| `CheckoutDto startPlanRequestCheckout(Long requestId)` | RN-SUB-016 |
| `CheckoutDto payPlanOnline(CreatePlanRequestCommand)` | RN-SUB-019 |
| `PlanPaymentSyncDto syncPlanPayment(String transactionId)` | RN-SUB-017 |
| `Page<PlanRequestDto> listRequests(PlanRequestStatus status, Pageable)` | Más recientes primero (`createdAt`, `id` descendente); `status` nulo = todos |
| `List<ReferenceMatchDto> listReferenceMatches(String reference)` | RN-SUB-015: solicitudes aprobadas con esa referencia (aviso previo a aprobar); 400 (`IllegalArgumentException`) si es nula o vacía |
| `PlanRequestDto approveRequest(Long, ApprovePlanRequestCommand)` | RN-SUB-010 |
| `PlanRequestDto rejectRequest(Long, RejectPlanRequestCommand)` | RN-SUB-011 |
| `StoreSubscriptionDto setPeriod(Long storeId, SetSubscriptionPeriodCommand)` | RN-SUB-012 |

DTOs, comandos y enums públicos en la raíz del módulo: `StoreSubscriptionDto`, `PlanRequestDto`, `PlanRequestPageDto`, `ReferenceMatchDto`, `PlanPaymentSyncDto`, `SyncPlanPaymentCommand`, `CreatePlanRequestCommand`, `ApprovePlanRequestCommand`, `RejectPlanRequestCommand`, `SetSubscriptionPeriodCommand`, `SubscriptionStatus`, `SubscriptionKind`, `BillingCycle`, `PlanRequestStatus`. Fechas `LocalDateTime` ISO sin zona.

## API Endpoints

| Método y ruta | Permisos | Descripción |
|---|---|---|
| `GET /api/v1/subscriptions/me` | Cualquier usuario autenticado del local | `StoreSubscriptionDto`: `storeId`, `status`, `kind`, `planCode`, `currentPeriodStart`, `currentPeriodEnd` (nulo en cortesía), `graceEndsAt` (nulo en cortesía), `pendingRequest` (`PlanRequestDto` de la solicitud `PENDING` del local, o `null`), `onlinePaymentAvailable` (boolean, RN-SUB-018). 404 si no hay local o suscripción |
| `POST /api/v1/subscriptions/me/requests` | `ADMINISTRATOR` | Cuerpo `{ planCode, billingCycle }` → 201 `PlanRequestDto`; 400 plan/ciclo inválido o sin precio; 404 sin local o sin suscripción; 409 ya hay una pendiente |
| `POST /api/v1/subscriptions/me/checkout` | `ADMINISTRATOR` | RN-SUB-019: cuerpo `{ planCode, billingCycle }` → 201 `{ reference, checkoutUrl, amountInCents, currency }`; mismos errores que `POST /me/requests`, más 409 pagos deshabilitados. Permitido con el local en solo lectura |
| `DELETE /api/v1/subscriptions/me/requests/{id}` | `ADMINISTRATOR` | 204; 404 si no es del local; 409 si no está pendiente |
| `POST /api/v1/subscriptions/me/requests/{id}/checkout` | `ADMINISTRATOR` | RN-SUB-016: 201 `{ reference, checkoutUrl, amountInCents, currency }`; 404 si no es del local; 409 no pendiente, pagos deshabilitados o pago en proceso; no llama a Wompi. Permitido con el local en solo lectura |
| `POST /api/v1/subscriptions/me/payments/sync` | `ADMINISTRATOR` | Cuerpo `{ transactionId }` (RN-SUB-017) → 200 `{ reference, status, statusMessage, planRequestStatus, paymentApplied }`; 400 id vacío o inválido; 404 la transacción no es de un pago del local; 409 pagos deshabilitados; 502 Wompi no responde. Permitido con el local en solo lectura |
| `GET /api/v1/backoffice/plan-requests?status=&channel=&page=&size=` | `SUPER_ADMIN` | `PlanRequestPageDto` (`content`, `totalElements`, `totalPages`, `number`, `size` en la raíz); `status` = `PENDING`/`APPROVED`/`REJECTED`/`CANCELED`/`ALL` (ausente = `ALL`; otro valor: 400); `channel` = `SUPPORT`/`ONLINE` (ausente = ambos; otro valor: 400); `size` máximo 100; más recientes primero |
| `GET /api/v1/backoffice/plan-requests/reference-matches?reference=` | `SUPER_ADMIN` | Lista de `ReferenceMatchDto` (`requestId`, `storeId`, `storeName`, `planCode`, `planName`, `billingCycle`, `reviewedAt`): las solicitudes `APPROVED` con esa referencia (RN-SUB-015); `[]` si no hay; 400 si `reference` falta o está en blanco |
| `POST /api/v1/backoffice/plan-requests/{id}/approve` | `SUPER_ADMIN` | Cuerpo `{ paymentReference }` → 200 `PlanRequestDto`; 400 referencia vacía o > 200; 404; 409 no pendiente o se paga en línea (RN-SUB-020) |
| `POST /api/v1/backoffice/plan-requests/{id}/reject` | `SUPER_ADMIN` | Cuerpo `{ reason }` → 200 `PlanRequestDto`; 400 motivo vacío o > 500; 404; 409 no pendiente o se paga en línea (RN-SUB-020) |
| `GET /api/v1/backoffice/subscriptions` | `SUPER_ADMIN` | Lista de `StoreSubscriptionDto` de todos los locales, la que vence primero primero y las cortesías al final, cada una con su solicitud pendiente (`SubscriptionFacade.listAll`) |
| `GET /api/v1/backoffice/stores/{storeId}/subscription` | `SUPER_ADMIN` | `StoreSubscriptionDto`; 404 si el local no tiene suscripción |
| `PUT /api/v1/backoffice/stores/{storeId}/subscription` | `SUPER_ADMIN` | Cuerpo `{ currentPeriodEnd: "2027-01-31" o null, reason }` → 200 `StoreSubscriptionDto`; 400 motivo vacío o fecha inválida; 404 local desconocido |

`PlanRequestDto`: `id`, `storeId`, `storeName`, `planCode`, `planName`, `billingCycle`, `amount`, `status`, `requestedBy`, `createdAt`, `reviewedBy`, `reviewedAt`, `paymentReference`, `rejectionReason`. `storeName` y `planName` los resuelve `StoreFacade` (el nombre del plan es el código si el plan ya no está en el catálogo). La lista se devuelve con los campos de paginación en la raíz (`PlanRequestPageDto`) porque la aplicación serializa un `Page` de Spring anidándolos bajo `page` (`VIA_DTO`) y la pantalla del back office lee `totalPages`/`totalElements` de la raíz.

Las consultas `PlanRequestRepository.findByStatus` (bandeja del `SUPER_ADMIN`), `findApprovedByReference` y `countApprovedByReference` (RN-SUB-015) son multi-local a propósito y están en `PLATFORM_WIDE` de `TenantScopedRepositoriesTest`; las consultas del local (crear, cancelar, `me`) siempre filtran por `store_id`.

## Pantalla del back office
`/backoffice/plans` ("Planes y suscripciones") reúne todo en tres pestañas (`?tab=`): **Locales** (una fila por local dueño de un plan con plan, tipo, estado, vencimiento, usuarios y solicitud pendiente; permite cambiar el plan, fijar el vencimiento y aprobar o rechazar; filtros "Por vencer" (7 días o menos), "Vencidos" y "Con solicitud"), **Historial de solicitudes** (`tab=requests`, incluye los pagos en línea sin terminar o por revisar) y **Catálogo de planes** (`tab=catalog`). La ruta anterior `/backoffice/plan-requests` redirige a `tab=requests`.

## Modelo de Datos
Ver `_database-schema.md` ("Tablas `store_subscriptions`, `subscription_events` y `plan_requests`"). Entidades `StoreSubscription`, `SubscriptionEvent`, `PlanRequest` en `internal/entities`; mapeo en `internal/mappers` (`StoreSubscriptionMapper`, `PlanRequestMapper`); la regla de tiempo vive en `SubscriptionPolicy` (`Clock`, días de prueba y de gracia).

## Configuración

| Propiedad | Variable de entorno | Por defecto |
|---|---|---|
| `subscriptions.trial-days` | `SUBSCRIPTIONS_TRIAL_DAYS` | 8 |
| `subscriptions.grace-days` | `SUBSCRIPTIONS_GRACE_DAYS` | 3 |
| `subscriptions.reminders.enabled` | `SUBSCRIPTIONS_REMINDERS_ENABLED` | `true` (en el perfil `test` es `false`) |
| `subscriptions.reminders.cron` | `SUBSCRIPTIONS_REMINDERS_CRON` | `0 0 8 * * *` (todos los días a las 08:00, hora del servidor) |

## Permisos
`GET /subscriptions/me`: `isAuthenticated()`. Solicitar y cancelar un plan, iniciar el pago y confirmarlo al volver de Wompi: `hasRole('ADMINISTRATOR')`. El listener de pago no tiene sesión (actor `wompi`, RN-SUB-018). Todo `/api/v1/backoffice/**` de este módulo: `hasRole('SUPER_ADMIN')`.

## Avisos diarios (job)
`SubscriptionReminderJob` (`internal/services`, `@Scheduled` con `subscriptions.reminders.cron`; no se crea con `subscriptions.reminders.enabled=false`) avisa **dentro de la app** (sin correos; el `SUPER_ADMIN` no recibe avisos) con `NotificationFacade.createNotification` y `linkPath` `/plan`. Cada pasada: (1) una consulta multi-local (`StoreSubscriptionRepository.findStoreIdsEndingBefore`, en `PLATFORM_WIDE` de `TenantScopedRepositoriesTest`) trae los locales con `current_period_end` no nulo y a 2 días o menos de vencer o ya vencido (deja fuera los que ya recibieron `READ_ONLY` de ese período); (2) cada local se procesa en **su propia transacción** (`SubscriptionReminders.remind`): toma primero el bloqueo de la fila (`findByIdForUpdate`), relee y decide con **una sola lectura del reloj**; un fallo se registra y no detiene a los demás. Un fallo de la consulta no se propaga (se registra).

Estado a avisar (solo el más alto, como máximo un aviso por local y pasada): `READ_ONLY` si el estado efectivo es `READ_ONLY`; si no `PAST_DUE` si es `PAST_DUE`; si no `ENDING_SOON` si es `TRIALING`/`ACTIVE` y `fin − ahora ≤ 2 días`; si no, nada. Un local ya en `READ_ONLY` tras pasadas perdidas recibe solo el de `READ_ONLY`. La cortesía sin fin nunca se avisa.

Una vez por período: solo se envía si `(last_notified_state, last_notified_period_end)` difiere de `(estado, fin actual)`; después se escriben esas dos columnas y ninguna otra (aprobar un plan o fijar el período las deja en `null`, así el período nuevo avisa de nuevo; el bloqueo previo evita pisar ese cambio con una copia vieja).

| Tipo | Título | Mensaje (fechas `dd/MM/yyyy`) |
|---|---|---|
| `SUBSCRIPTION_ENDING_SOON` (prueba) | Tu período de prueba termina pronto | Tu prueba vence el {fin}. Solicita un plan en Mi plan para seguir operando. |
| `SUBSCRIPTION_ENDING_SOON` (pagado) | Tu plan vence pronto | Tu plan vence el {fin}. Renuévalo en Mi plan. |
| `SUBSCRIPTION_PAST_DUE` | Tu plan venció | Tienes hasta el {fin de la gracia} para renovarlo antes de que el local quede en solo lectura. |
| `SUBSCRIPTION_READ_ONLY` | Tu local está en solo lectura | Puedes consultar tu información, pero no registrar operaciones. Renueva tu plan en Mi plan. |

Con varias instancias no hace falta un bloqueo distribuido: el bloqueo de la fila y las dos columnas impiden el aviso doble. Los tests llaman a `runOnce()` con un `Clock` fijo.

## Solo lectura (T3)
Cuando el estado efectivo del local es `READ_ONLY`, `JwtAuthenticationFilter` consulta `SubscriptionFacade.isReadOnly(storeId)` y responde `403` con `{"error":"SubscriptionReadOnly", ...}` a toda petición que no sea `GET`/`HEAD`/`OPTIONS` fuera de la lista permitida; el `SUPER_ADMIN` nunca se bloquea y, si la comprobación falla, el filtro responde `503` (`SubscriptionCheckUnavailable`) en lugar de dejar pasar. La lista permitida, los rechazos y los detalles están en `backend/docs/_security.md`.
