<!-- spec-version: 0.1 (propuesta, sin implementar) | last-updated: 2026-12-09 -->
# Módulo: Sales — Operación sin conexión (ventas en cola)

> **Estado: propuesta para aprobar. No hay código.** Alto riesgo en tres frentes: stock (venta física que el servidor aún no conoce), facturación electrónica (la factura se emite tarde) y seguridad (datos de venta guardados en el dispositivo). Se implementa por fases y cada una con verificación independiente.

## Problema
Hoy el POS es **online-only**: el service worker (`frontend/public/sw.js`) no cachea nada a propósito y `POST /sales` necesita al servidor. Un corte de internet detiene todas las cajas del local. En una tienda con mucho movimiento y señal inestable, eso significa clientes esperando o ventas anotadas a mano.

## Alcance decidido: horas sin conexión
El caso de diseño es una tienda que puede pasar **horas** sin internet (hasta un turno completo), no solo cortes de minutos. Eso obliga a cubrir lo que un corte corto no necesita: recargar la app sin red, abrir y cerrar la caja sin servidor, no perder datos del dispositivo y tener resuelta la factura DIAN tardía.

## Objetivo
Que un vendedor con turno abierto pueda **seguir cobrando en efectivo** cuando se cae la conexión, y que esas ventas se envíen solas, **una sola vez**, al volver internet. Sin conexión no se inventa nada que el servidor no pueda reconciliar después.

## Lo que ya existe y se reutiliza
- `POST /sales` con header `Idempotency-Key`: el servidor guarda la venta con su clave y un reenvío devuelve la original sin repetir stock ni caja (`SaleFacade.registerSale(command, key)`, `findByIdempotencyKey`). Es la base de la cola.
- Stock atómico y condicional (`adjustStock`), caja por turno con bloqueo `last_activity_at` (RN-CAJ-008) y reconexión del stream de stock con resincronización.
- Las presentaciones (paquetes) viajan como `presentationId` + `quantity`.

## Qué cambia respecto a una venta en línea
Una venta hecha sin conexión **ya ocurrió en el mostrador** cuando llega al servidor: el producto salió y el cliente pagó. El servidor ya no puede "rechazarla" como rechaza una en línea; solo puede **registrarla y marcar lo que no cuadra**. De ahí las reglas siguientes.

## Reglas de negocio
- **RN-OFF-001 (Qué se puede vender sin conexión):** solo pago en **efectivo** y solo con un **turno de caja abierto** en el dispositivo. Quedan fuera: fiado (necesita el saldo del cliente), tarjeta y transferencia (necesitan confirmación externa), servicios con cita y descuentos que dependan del servidor. Los medios no permitidos se deshabilitan con el aviso "Sin conexión: solo efectivo".
- **RN-OFF-002 (Cuándo se entra en modo sin conexión):** solo ante un **fallo de red** del cobro (sin respuesta o tiempo agotado). Un error de la aplicación (400, 403, 409, 500) **nunca** manda la venta a la cola: se muestra al cajero como hoy. `navigator.onLine` no se usa para decidir, porque miente.
- **RN-OFF-003 (Clave de idempotencia):** la clave se genera **antes** del primer intento y se guarda con la venta. Si el primer envío llegó al servidor pero la respuesta se perdió (caso típico de señal mala), el reenvío con la misma clave devuelve la venta ya registrada. Es la protección contra el doble cobro y contra el doble descuento de stock.
- **RN-OFF-004 (Cola local):** las ventas pendientes se guardan en **IndexedDB** (nunca `localStorage`: tiene tope pequeño y es síncrono), antes de mostrar "venta registrada". Cada una lleva: clave, líneas (producto, presentación, cantidad, **precio cobrado**), cliente, efectivo recibido, hora local (`occurredAt`) y el turno de caja. Se envía en orden de creación, una a la vez, y se borra solo tras la confirmación del servidor.
- **RN-OFF-005 (Número de ticket):** el servidor asigna `FACT-NNNNNN` al registrar. Sin conexión el ticket muestra un número **provisional** `OFF-<dispositivo>-<n>`, claramente distinto. Al sincronizar, la venta recibe su `FACT-` definitivo y se guarda la relación (`offline_ref`). El número provisional **no es** un documento fiscal.
- **RN-OFF-006 (Precio):** el precio es el del catálogo guardado en el dispositivo al vender. Al sincronizar, el servidor **registra el precio cobrado**, pero lo compara con el vigente: si difiere, la venta queda marcada `price_mismatch` para revisión (no se reescribe lo que ya se cobró). Hay un tope de diferencia aceptable y, por encima, se rechaza la línea y el caso queda para el administrador. *(Ver pregunta 2: aceptar un precio del cliente rompe la regla "los precios siempre vienen del servidor".)*
- **RN-OFF-007 (Stock y sobreventa):** (con varios dispositivos, el faltante recae en la venta que **llega** después al servidor, no en la que ocurrió después en el mostrador; por eso la bandeja de revisión agrupa por producto y no por venta.)
   al sincronizar se descuenta con el mismo `adjustStock` condicional. Si no alcanza (otro dispositivo o una venta en línea vendió lo último), el stock **nunca queda negativo**: la venta se registra igual, el stock baja hasta 0 y la diferencia se guarda en `offline_stock_shortfalls` (venta, producto, unidades que faltaron) para que el administrador la resuelva con un ajuste de inventario. Se muestra en una bandeja "Ventas sin conexión por revisar".
- **RN-OFF-008 (Caja):** la venta se vincula al turno que el cajero tenía abierto al vender. Si ese turno ya se cerró cuando llega la venta, no se reabre: queda sin turno y marcada `late`, y entra por la adopción de ventas (`../cashregister/adopcion-ventas.md`). Un cierre de caja con ventas pendientes en el dispositivo **avisa** y recomienda sincronizar primero.
- **RN-OFF-009 (Facturación electrónica):** la factura DIAN se emite **al sincronizar** (el evento `SaleCompletedEvent` ocurre en ese momento), no al cobrar. Una factura emitida horas después de la venta puede incumplir los plazos de la DIAN, que prevé un procedimiento de **contingencia** cuando falla el sistema. **No está verificado** qué exige la DIAN en este caso ni si Alegra lo soporta en su API: es el punto más delicado y se resuelve antes de la fase de facturación. *(Ver pregunta 1.)*
- **RN-OFF-010 (Límites):** máximo `offline.max-pending` ventas pendientes por dispositivo (por defecto 500, pensado para un turno completo) y `offline.max-age-hours` desde la primera (por defecto 24). Al llegar al tope, el POS deja de aceptar ventas sin conexión y avisa. Evita acumular un día entero de ventas sin que nadie las revise.
- **RN-OFF-011 (Sesión):** el access token dura 15 minutos y el refresh token 7 días (`security.jwt.*`). Sin conexión el access token vence, pero el POS no lo necesita para vender: la cola solo lo usa al sincronizar, y el primer envío renueva la sesión con el refresh de forma transparente (ya lo hace `http.js`). Pasados 7 días sin conexión habría que iniciar sesión de nuevo. Si la sesión caducó del todo, la cola **se conserva** y se envía al iniciar sesión **el mismo usuario**; con otro usuario no se envía y se le avisa al administrador. La cola nunca se borra sola.
- **RN-OFF-012 (Seguridad del dispositivo):** la cola guarda ventas y el nombre de clientes. No guarda tokens, contraseñas ni datos de pago. Se limpia al cerrar sesión **solo si está vacía**; con ventas pendientes, cerrar sesión pide confirmación y las conserva cifradas con la clave del usuario o las envía antes. *(Ver pregunta 4.)*
- **RN-OFF-014 (Abrir caja sin conexión):** si la conexión ya estaba caída al empezar, el servidor no puede abrir el turno y, por RN-OFF-001, no se podría vender. Se permite un **turno provisional local**: guarda fondo inicial y hora, y al sincronizar se registra con `POST /cash-sessions/open-offline` (hora de apertura = la del dispositivo, dentro de la ventana de RN-OFF-017). Si el usuario ya tiene un turno abierto en el servidor, no se crea otro: las ventas se vinculan a ese.
- **RN-OFF-015 (Cerrar caja sin conexión):** el cajero cuenta el efectivo y el cierre queda en la cola **después** de todas las ventas del turno. Al sincronizar se envían primero las ventas y por último el cierre; el servidor calcula el efectivo esperado con todo lo ya registrado y congela la diferencia como en un cierre normal. Hasta entonces el turno figura abierto para el administrador (con la marca "cierre pendiente de sincronizar").
- **RN-OFF-016 (No perder la cola):** son horas de ventas en un solo dispositivo. Al activar el modo se pide `navigator.storage.persist()` para que el navegador no borre IndexedDB por falta de espacio, y si lo niega se avisa. Hay un botón **"Descargar respaldo de ventas pendientes"** (archivo CSV/JSON legible) como último recurso, y el POS lo ofrece antes de cerrar sesión o al acercarse al tope. Se pide no limpiar datos del navegador mientras haya pendientes.
- **RN-OFF-017 (Reloj y stock local):** `occurredAt` viene del reloj del dispositivo; el servidor lo acepta solo dentro de una ventana (`offline.max-age-hours` + margen) y lo contrasta con la hora de llegada. Cada venta sin conexión **descuenta del stock local del catálogo guardado**, para que un mismo dispositivo no venda dos veces lo mismo; no ve las ventas de otros dispositivos, y por eso la sobreventa (RN-OFF-007) crece con las horas.
- **RN-OFF-018 (Cuota de stock por dispositivo):** con tres o más dispositivos vendiendo a la vez, cada uno ve solo su propio stock local y la sobreventa es probable. Mientras hay conexión, el catálogo local guarda por producto una **cuota sin conexión** = `stock actual ÷ turnos de caja abiertos del local` (redondeo hacia abajo), calculada por el servidor al entregar el catálogo (`GET /products/pos` añade `offlineQuota`). Sin conexión, cada dispositivo puede vender de un producto hasta su cuota. Si el corte es de todo el local (lo habitual: el mismo router), la suma de las cuotas nunca supera el stock y **no hay sobreventa**. Si el corte es de un solo dispositivo mientras los demás siguen en línea, la cuota queda desactualizada y la protección es parcial.
  - Pasar la cuota **no se bloquea por defecto**: el POS avisa ("Superas lo que te toca sin conexión: puede faltar stock") y pide confirmar; la línea queda marcada `over_quota`. Un ajuste del local (`offline.quota-mode`: `WARN` por defecto o `BLOCK`) permite bloquear. *(Ver pregunta 6.)*
  - La cuota es una guía, no una reserva: no bloquea stock en el servidor, así que no afecta a las ventas en línea.
- **RN-OFF-013 (Dispositivos):** la cola es del dispositivo, no del usuario en la nube. Dos dispositivos con el mismo vendedor tienen colas independientes. Un solo envío a la vez por dispositivo (candado entre pestañas con Web Locks) para no enviar la misma venta dos veces en paralelo.

## Contrato del servidor (propuesto)
- `POST /api/v1/sales` no cambia para ventas en línea.
- `POST /api/v1/sales/offline` (cuerpo de venta + `offlineRef`, `occurredAt`, `deviceId`; header `Idempotency-Key`): registra una venta ya ocurrida. Distinto endpoint para que **ninguna ruta en línea cambie de comportamiento** (rechazar vs registrar y marcar). Rechaza lo no permitido en RN-OFF-001. Responde `201` con la venta y la lista de avisos (`price_mismatch`, `stock_shortfall`, `late`).
- `GET /api/v1/sales/offline/review` (administrador/supervisor): bandeja de ventas con avisos.
- Migración (sin `CHECK … IN`, sin índices parciales; la siguiente libre al implementar, hoy `V60`): en `sales`, `offline_ref VARCHAR(40)`, `occurred_at TIMESTAMP`, `offline_flags VARCHAR(100)`; tabla `offline_stock_shortfalls`.

## Frontend
- **Respaldo y almacenamiento:** ver RN-OFF-016; el estado del almacenamiento (persistente o no, espacio libre) se muestra junto al contador de pendientes.
- **Service worker:** pasa de "no cachear nada" a cachear **solo los archivos estáticos** de la aplicación (HTML, JS, CSS, íconos) para que abra sin red. Nunca cachea respuestas de `/api`. Se versiona para que una actualización no deje una app vieja con la cola nueva.
- **Catálogo local:** una copia de `/products/pos` en IndexedDB, refrescada en cada carga correcta. Sin ella no hay modo sin conexión. Se invalida al cambiar de sucursal o de usuario.
- **Estado de conexión:** indicador en el POS ("En línea / Sin conexión · N pendientes"), detectado por el fallo real de un cobro o de una consulta ligera a la API, no por `navigator.onLine`.
- **Envío:** al recuperar conexión, un proceso en segundo plano envía la cola en orden. Los avisos se muestran al cajero; los errores definitivos (rechazada por RN-OFF-001 o por tope de precio) quedan en la bandeja del administrador, nunca se pierden en silencio.
- **Voz y tiempo real:** el asistente de voz y el stream de stock se desactivan sin conexión; al volver, el stream hace su resincronización normal.

## Concurrencia y orden
- Al volver la conexión, tres o más dispositivos envían a la vez (hasta `offline.max-pending` cada uno). Cada dispositivo envía **una venta por vez** y reduce el ritmo ante un `429` o un error de servidor, para no saturar la API ni el pool de conexiones. Las ventas de distintos dispositivos compiten por las mismas filas de producto, que ya se resuelven con el `UPDATE` atómico de stock; el bloqueo de caja (`last_activity_at`) es por turno, así que los dispositivos no se bloquean entre sí.
- Cada venta de la cola se registra en **su propia transacción**; un lote no es atómico: si la 5.ª falla, las 4 anteriores quedan registradas y la 5.ª reporta su error.
- El orden es por `occurredAt` dentro de un dispositivo; entre dispositivos no hay orden garantizado, y no se necesita: lo que se protege es que el stock no baje de 0 y que cada venta cuente una sola vez.
- No se usa `SELECT … FOR UPDATE` + mutar entidad (regla de `CLAUDE.md`): se reutiliza el `UPDATE` atómico de stock y el de `last_activity_at`.

## Riesgos
1. **Facturación en contingencia** (alto, sin verificar): ver RN-OFF-009.
2. **Sobreventa**: la venta ya salió; el sistema solo puede avisar (RN-OFF-007). Con horas sin red es más frecuente; el costo es operativo, no técnico.
2b. **Pérdida de la cola** (alto): el navegador puede borrar IndexedDB o el cajero limpiar datos; son horas de ventas de efectivo. Mitigación en RN-OFF-016.
3. **Precio del cliente**: abrir la puerta a un precio enviado por el dispositivo es una superficie de abuso. Mitigación: tope, marca y auditoría; solo vendedores con turno abierto; solo efectivo.
4. **Datos en el dispositivo**: ventas en IndexedDB legibles por quien tenga el equipo. Mitigación: sin datos de pago ni tokens y limpieza controlada.
5. **Duplicados**: cubiertos por la clave de idempotencia; hay que probarlo con cortes a mitad de envío.
6. **Reloj del dispositivo**: `occurredAt` viene del cliente; se acepta solo dentro de una ventana razonable respecto a la hora del servidor.
7. **Service worker mal versionado**: una app cacheada vieja contra una API nueva. Mitigación: versión de la cola y de la app, y rechazo con aviso si no coinciden.

## Plan de implementación
| # | Unidad | Riesgo |
|---|---|---|
| O1 | Endpoint `POST /sales/offline`, migración, avisos y bandeja de revisión (backend, sin frontend) | **stock, contrato** |
| O2 | Cola en IndexedDB, catálogo local, envío ordenado y reintentos (frontend) | duplicados |
| O3 | Service worker de estáticos y manejo de versión. **Va antes que O2**: con horas sin red el cajero recarga o reabre la app | bajo / despliegue |
| O4 | Caja: turno provisional (`open-offline`), cierre en cola, venta tardía | **caja, orden de envío** |
| O5 | Facturación: emisión al sincronizar y contingencia DIAN | **fiscal, bloqueada por la pregunta 1** |

O1 y O5 van en commits propios y con verificación independiente. Nada se activa por defecto: lo enciende el `SUPER_ADMIN` por local (`offline.enabled` + ajuste por tienda, como `cash_register_settings`).

## Pruebas requeridas
- **Idempotencia:** el mismo envío dos veces (y con corte a mitad) crea una sola venta y descuenta el stock una sola vez.
- **Sobreventa:** dos dispositivos venden la última unidad sin conexión; ambas se registran, el stock queda en 0 (nunca negativo) y queda un faltante registrado.
- **Efectivo y turno:** rechaza medios de pago no permitidos y ventas sin turno; con el turno cerrado queda `late`.
- **Precio:** diferencia dentro del tope queda marcada; fuera del tope se rechaza la línea.
- **Regresión:** `POST /sales` en línea se comporta exactamente como hoy.
- **Frontend:** un error 400 no entra a la cola; un fallo de red sí; recargar la página con ventas pendientes no las pierde; dos pestañas no envían la misma venta a la vez.

## Preguntas abiertas
1. **Factura DIAN de una venta sin conexión:** ¿se emite al sincronizar (hasta horas después) o hay que usar el procedimiento de contingencia de la DIAN? Hay que confirmarlo con Alegra y con el contador del cliente. Hasta entonces, O5 no se implementa.
2. **Precio sin conexión:** ¿se acepta el precio del catálogo guardado en el dispositivo (con marca y tope) o se vende solo a precio ya conocido y se bloquea cualquier cambio de precio mientras haya cola?
3. **Medios de pago:** ¿solo efectivo (propuesta) o también tarjeta y Nequi con confirmación manual?
4. **Cerrar sesión con ventas pendientes:** ¿se conservan cifradas en el dispositivo (propuesta) o se obliga a sincronizar antes de salir?
5. ~~Alcance real~~ Resuelta: **horas sin conexión**. La pregunta 1 (DIAN) deja de ser opcional.
6. **Pasar la cuota (RN-OFF-018):** ¿solo avisar y marcar la venta (`WARN`, propuesta) o bloquearla (`BLOCK`)? Bloquear evita sobreventa pero puede dejar al cajero sin poder cobrar algo que sí hay en el mostrador.
7. ~~Cuántos dispositivos~~ Resuelta: **tres o más** a la vez; de ahí la cuota por dispositivo.
