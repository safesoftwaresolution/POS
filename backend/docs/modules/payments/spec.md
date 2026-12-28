<!-- spec-version: 1.0 | last-updated: 2026-12-04 -->
# Módulo: Pagos en línea (Payments)

Cobra en línea, con la cuenta Wompi de la plataforma (Web Checkout por redirección, pago único), lo que otros módulos le piden. Hoy solo cobra las solicitudes de plan (`plan_requests`, módulo `subscriptions`). Es el único módulo que conoce Wompi (llaves, firmas, HTTP). Este spec cubre T1 de FEAT-041 (`odd/tasks/wompi-plan-payments.md`); los endpoints y el listener de `subscriptions` son T2.

Fuera de alcance: cobros de ventas del POS, cobro automático/recurrente, guardar tarjetas y reembolsos (se hacen a mano en el panel de Wompi).

## Dependencias
- **Requiere**: nada de otros módulos (`stores` solo por la FK `payment_attempts.store_id`). No conoce `subscriptions`: le avisa con `PaymentApprovedEvent`.
- **Requerido por**: `subscriptions` (usa solo `PaymentFacade` y escucha `PaymentApprovedEvent`).
- **Datos propios**: `payment_attempts` (V86).

## Configuración
Propiedades en `application.properties`, cada una con su variable de entorno. Los secretos nunca van en el repositorio ni en la base, y nunca se loguean ni se devuelven.

| Propiedad | Variable | Por defecto |
|---|---|---|
| `payments.wompi.enabled` | `WOMPI_ENABLED` | `false` |
| `payments.wompi.environment` | `WOMPI_ENVIRONMENT` | `sandbox` (o `production`) |
| `payments.wompi.public-key` | `WOMPI_PUBLIC_KEY` | sin valor |
| `payments.wompi.private-key` | `WOMPI_PRIVATE_KEY` | sin valor |
| `payments.wompi.events-secret` | `WOMPI_EVENTS_SECRET` | sin valor |
| `payments.wompi.integrity-secret` | `WOMPI_INTEGRITY_SECRET` | sin valor |
| `payments.wompi.api-url` | `WOMPI_API_URL` | `https://sandbox.wompi.co/v1` (sandbox) / `https://production.wompi.co/v1` (producción) |
| `payments.wompi.checkout-url` | `WOMPI_CHECKOUT_URL` | `https://checkout.wompi.co/p/` |
| `payments.wompi.reconcile.enabled` | `WOMPI_RECONCILE_ENABLED` | `true` |
| `payments.wompi.reconcile.interval` | `WOMPI_RECONCILE_INTERVAL_MS` | `300000` (ms) |

**Arranque (fail-fast, `WompiStartupValidator`)**: con `enabled=true`, un ambiente desconocido, una llave vacía o con el prefijo de otro ambiente aborta el arranque con un mensaje que nombra la propiedad (nunca el valor). Prefijos en sandbox: `pub_test_`, `prv_test_`, `test_events_`, `test_integrity_`; en producción: `pub_prod_`, `prv_prod_`, `prod_events_`, `prod_integrity_`. Con `enabled=false` arranca sin llaves. Un solo juego de llaves por despliegue: el ambiente lo fija `WOMPI_ENVIRONMENT`.

El perfil `test` fija `payments.wompi.enabled=false` y `payments.wompi.reconcile.enabled=false`. `docker-compose.prod.yml` lleva las variables, vacías.

## API pública del módulo (`PaymentFacade`)
Es lo único que otro módulo puede usar. Errores: `IllegalStateException` = 409, `IllegalArgumentException` = 400, `EntityNotFoundException` = 404, `PaymentProviderUnavailableException` = 502 (el módulo registra su propio `@RestControllerAdvice` con prioridad máxima para el 502, que sirve también a los controladores de otros módulos).

| Método | Qué hace |
|---|---|
| `boolean isOnlinePaymentEnabled()` | `payments.wompi.enabled`. |
| `CheckoutDto createCheckout(CreateCheckoutCommand)` | `CreateCheckoutCommand(purpose, purposeId, storeId, amount, createdBy)` → `CheckoutDto(reference, checkoutUrl, amountInCents, currency)` (RN-PAY-002). 409 deshabilitado o pago en proceso; 400 comando incompleto, propósito desconocido, monto no positivo o con fracciones de centavo. |
| `PaymentSyncDto syncTransaction(Long storeId, String transactionId)` | Consulta Wompi y aplica el resultado (RN-PAY-005). `PaymentSyncDto(reference, status, statusMessage, purpose, purposeId, providerTransactionId)`; `status` es `PaymentStatus`. |

Evento público: `PaymentApprovedEvent(reference, purpose, purposeId, storeId, amountInCents, providerTransactionId)`. Propósito conocido hoy: `PaymentPurposes.PLAN_REQUEST` (`purposeId` = id de la solicitud). Quien lo escucha debe usar un `@EventListener` síncrono: corre dentro de la transacción que aprueba el intento (RN-PAY-004).

## Reglas de Negocio

### RN-PAY-001 — Intentos de pago
Cada checkout crea una fila de `payment_attempts` en estado `PENDING`, con la referencia, el monto en centavos, la moneda `COP` y el ambiente (`SANDBOX`/`PRODUCTION`) con que se creó. Estados: `PENDING`, `APPROVED`, `DECLINED`, `VOIDED`, `ERROR`, `MISMATCH`; `APPROVED` y `MISMATCH` nunca cambian. Los fallidos (`DECLINED`, `VOIDED`, `ERROR`) solo cambian si llega **otra** transacción con la misma referencia (RN-PAY-004).

### RN-PAY-002 — Iniciar el pago
- Con Wompi deshabilitado: 409 "Los pagos en línea no están disponibles".
- Si el mismo `purpose` + `purposeId` ya tiene un intento `PENDING` con `provider_transaction_id` (un pago en proceso, p. ej. PSE): 409 "Ya hay un pago en proceso para esta solicitud".
- `reference` = `PLAN-{purposeId}-{12 caracteres aleatorios}`, único por intento y nunca reutilizado (un intento sin pago iniciado se deja `PENDING` y el siguiente checkout crea otro).
- `amountInCents` = `amount × 100`, exacto (`movePointRight(2).longValueExact()`); fracciones de centavo o monto ≤ 0: 400.
- `checkoutUrl` = `checkout-url` con los parámetros GET `public-key`, `currency=COP`, `amount-in-cents`, `reference`, `signature:integrity` y `redirect-url` = `{app.frontend-url}/plan`; los valores van codificados para URL.
- Firma de integridad, en el servidor: SHA-256 en hexadecimal de `"<reference><amountInCents><currency><integritySecret>"`, sin separadores. El secreto de integridad y la llave privada nunca salen en la URL.

### RN-PAY-003 — Webhook
`POST /api/v1/payments/wompi/events`, público (sin JWT; `permitAll` declarado antes de `/api/v1/**`, solo para `POST`). Con Wompi deshabilitado: 404. Orden:
1. JSON ilegible, o sin `signature.properties`, `signature.checksum` o `timestamp`: 400.
2. Firma: se concatena, en el orden de `signature.properties` **leído del evento** (nunca fijo en el código), el valor de cada propiedad resuelto bajo `data` (`transaction.id` → `data.transaction.id`; números como su texto entero), luego `timestamp` y luego el secreto de eventos; SHA-256 en hexadecimal comparado con `signature.checksum` sin distinguir mayúsculas y en tiempo constante. Una propiedad que no se puede resolver cuenta como firma inválida.
3. Firma inválida o `environment` distinto del configurado (`test` ↔ sandbox, `prod` ↔ producción): 401 `{"error":"InvalidSignature"}`, sin tocar nada.
4. `event` distinto de `transaction.updated`: 200 sin efecto. Referencia desconocida: 200 sin efecto y log WARN.
5. Si no, aplica la transacción (RN-PAY-004) y responde 200. Un error inesperado responde 5xx para que Wompi reintente (a los 30 min, 3 h y 24 h).

> Nota sobre el ejemplo de la documentación de Wompi: con propiedades `["transaction.id","transaction.status","transaction.amount_in_cents"]`, valores `1234-1610641025-49201`, `APPROVED`, `4490000`, `timestamp` `1530291411` y secreto `prod_events_OcHnIzeBl5socpwByQ4hA52Em3USQ93Z`, la concatenación que la documentación describe (`1234-1610641025-49201APPROVED44900001530291411prod_events_…`) da el SHA-256 `5a18ec5e8fdb7df463e9f94774cba8f583ba21bd04a09ceff2ea68a4bc0aefbe` (verificado con `openssl dgst -sha256`). El checksum que la documentación imprime junto al ejemplo (`3476DDA5…8BD0`) no es el SHA-256 de esa concatenación: es un valor ilustrativo inconsistente de su página. Los tests fijan el valor real.

### RN-PAY-004 — Aplicar una transacción (un solo camino)
Lo usan el webhook, `syncTransaction` y el job de conciliación (`PaymentApplier`). Transacción corta, nunca con una llamada HTTP dentro. La primera lectura es un **bloqueo de escritura** del intento por `reference` (`PESSIMISTIC_WRITE`):
- **Reintento en Wompi**: tras un pago fallido, el checkout deja reintentar y crea otra transacción (otro id) con la **misma referencia** (<https://docs.wompi.co/docs/colombia/reintento-de-pago/>). Por eso un intento fallido acepta una transacción con otro id: si está aprobada, aprueba el intento; si está pendiente, lo reabre a `PENDING` (sin `finalized_at`) para que la conciliación siga el reintento.
- La misma transacción repetida sobre un intento fallido no cambia nada (idempotente). Un intento `APPROVED` o `MISMATCH` tampoco cambia nunca; si llega otra transacción aprobada con su referencia, queda un log ERROR para revisarla a mano.
- Con un reintento en proceso (`PENDING`), el fallo tardío de la transacción anterior se ignora.
- Si la transacción se puede aplicar: guarda `provider_transaction_id`, `payment_method_type`, `status_message` y `updated_at`. Si Wompi dice `PENDING` (o un estado desconocido) queda así. Si `amount_in_cents` o `currency` no coinciden con el intento: queda `MISMATCH` (log ERROR, no se aprueba nada). Si no, toma el estado de Wompi y en los finales pone `finalized_at`.
- Al pasar a `APPROVED` publica `PaymentApprovedEvent` **dentro de la misma transacción** (listener síncrono): o se confirman juntos el intento y lo que el pago compra, o ninguno (si el listener falla, el intento conserva su estado anterior).
- Todas las marcas de tiempo salen de un `java.time.Clock` inyectable (bean `Clock` por defecto, `@ConditionalOnMissingBean`).

### RN-PAY-005 — Volver de Wompi (`syncTransaction`)
Wompi redirige a `/plan?id=<transactionId>`. Con Wompi deshabilitado: 409. El `transactionId` debe cumplir `[A-Za-z0-9-]{1,64}` (si no, 400, sin llamar a Wompi). Consulta `GET {api-url}/transactions/{transactionId}` con `Authorization: Bearer <private-key>` mediante `OutboundHttp.restClient()` y fuera de cualquier transacción. Si la referencia de la respuesta no es de un intento de `storeId`: 404 (el mismo mensaje exista o no el intento en otro local). Wompi caído, error HTTP, JSON inválido, campos faltantes o una transacción con otro id: 502 "No se pudo consultar el pago en Wompi". La redirección por sí sola nunca aprueba nada: solo cuenta lo que responde Wompi.

### RN-PAY-006 — Conciliación (`PaymentReconciliationJob`)
Activo con `payments.wompi.enabled=true` y `payments.wompi.reconcile.enabled=true`. Cada `reconcile.interval` ms (`fixedDelay`), los intentos `PENDING` con `provider_transaction_id`, `updated_at` de hace más de 2 minutos y creados en los últimos 7 días se consultan en Wompi (sin transacción abierta) y se aplican con RN-PAY-004, cada uno en su propia transacción. Un error en uno se registra y no detiene a los demás. Los intentos sin `provider_transaction_id` (el usuario abandonó el checkout) no se consultan, ni los fallidos: un reintento cuyo webhook no llega nunca y sin regreso del usuario no se detecta solo (la documentación de Wompi no ofrece consulta por referencia). Si la transacción consultada no trae la referencia del intento, no se aplica.

## API Endpoints
| Método | Ruta | Acceso | Descripción |
|---|---|---|---|
| POST | `/api/v1/payments/wompi/events` | Público (firma del evento) | Webhook de Wompi (RN-PAY-003). Oculto en OpenAPI. |

Los endpoints que usan la fachada (iniciar el pago y volver de Wompi) viven en `subscriptions` (`/api/v1/subscriptions/me/...`, T2).

## Modelo de Datos
`payment_attempts` (V86), tabla nueva sin `CHECK` por el bug de H2 2.4.x; ver `_database-schema.md`.

## Permisos
El webhook no usa JWT. El resto del módulo no expone HTTP propio: los controladores que llamen a `PaymentFacade` imponen sus roles.
