<!-- spec-version: 0.1 (propuesta, sin implementar) | last-updated: 2026-12-09 -->
# Módulo: Sales — Operación sin conexión (ventas en cola)

> **Estado: propuesta para aprobar. No hay código.** Alto riesgo en tres frentes: stock (venta física que el servidor aún no conoce), facturación electrónica (la factura se emite tarde) y seguridad (datos de venta guardados en el dispositivo). Se implementa por fases y cada una con verificación independiente.

## Problema
Hoy el POS es **online-only**: el service worker (`frontend/public/sw.js`) no cachea nada a propósito y `POST /sales` necesita al servidor. Un corte de internet detiene todas las cajas del local. En una tienda con mucho movimiento y señal inestable, eso significa clientes esperando o ventas anotadas a mano.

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
- **RN-OFF-007 (Stock y sobreventa):** al sincronizar se descuenta con el mismo `adjustStock` condicional. Si no alcanza (otro dispositivo o una venta en línea vendió lo último), el stock **nunca queda negativo**: la venta se registra igual, el stock baja hasta 0 y la diferencia se guarda en `offline_stock_shortfalls` (venta, producto, unidades que faltaron) para que el administrador la resuelva con un ajuste de inventario. Se muestra en una bandeja "Ventas sin conexión por revisar".
- **RN-OFF-008 (Caja):** la venta se vincula al turno que el cajero tenía abierto al vender. Si ese turno ya se cerró cuando llega la venta, no se reabre: queda sin turno y marcada `late`, y entra por la adopción de ventas (`../cashregister/adopcion-ventas.md`). Un cierre de caja con ventas pendientes en el dispositivo **avisa** y recomienda sincronizar primero.
- **RN-OFF-009 (Facturación electrónica):** la factura DIAN se emite **al sincronizar** (el evento `SaleCompletedEvent` ocurre en ese momento), no al cobrar. Una factura emitida horas después de la venta puede incumplir los plazos de la DIAN, que prevé un procedimiento de **contingencia** cuando falla el sistema. **No está verificado** qué exige la DIAN en este caso ni si Alegra lo soporta en su API: es el punto más delicado y se resuelve antes de la fase de facturación. *(Ver pregunta 1.)*
- **RN-OFF-010 (Límites):** máximo `offline.max-pending` ventas pendientes por dispositivo (por defecto 200) y `offline.max-age-hours` desde la primera (por defecto 24). Al llegar al tope, el POS deja de aceptar ventas sin conexión y avisa. Evita acumular un día entero de ventas sin que nadie las revise.
- **RN-OFF-011 (Sesión):** sin conexión no se puede renovar el token. El POS sigue vendiendo con la sesión que ya tiene hasta que venza; al volver internet, el primer envío renueva la sesión de forma transparente (ya lo hace `http.js`). Si la sesión caducó del todo, la cola **se conserva** y se envía al iniciar sesión **el mismo usuario**; con otro usuario no se envía y se le avisa al administrador. La cola nunca se borra sola.
- **RN-OFF-012 (Seguridad del dispositivo):** la cola guarda ventas y el nombre de clientes. No guarda tokens, contraseñas ni datos de pago. Se limpia al cerrar sesión **solo si está vacía**; con ventas pendientes, cerrar sesión pide confirmación y las conserva cifradas con la clave del usuario o las envía antes. *(Ver pregunta 4.)*
- **RN-OFF-013 (Dispositivos):** la cola es del dispositivo, no del usuario en la nube. Dos dispositivos con el mismo vendedor tienen colas independientes. Un solo envío a la vez por dispositivo (candado entre pestañas con Web Locks) para no enviar la misma venta dos veces en paralelo.

## Contrato del servidor (propuesto)
- `POST /api/v1/sales` no cambia para ventas en línea.
- `POST /api/v1/sales/offline` (cuerpo de venta + `offlineRef`, `occurredAt`, `deviceId`; header `Idempotency-Key`): registra una venta ya ocurrida. Distinto endpoint para que **ninguna ruta en línea cambie de comportamiento** (rechazar vs registrar y marcar). Rechaza lo no permitido en RN-OFF-001. Responde `201` con la venta y la lista de avisos (`price_mismatch`, `stock_shortfall`, `late`).
- `GET /api/v1/sales/offline/review` (administrador/supervisor): bandeja de ventas con avisos.
- Migración (sin `CHECK … IN`, sin índices parciales; la siguiente libre al implementar, hoy `V60`): en `sales`, `offline_ref VARCHAR(40)`, `occurred_at TIMESTAMP`, `offline_flags VARCHAR(100)`; tabla `offline_stock_shortfalls`.

## Frontend
- **Service worker:** pasa de "no cachear nada" a cachear **solo los archivos estáticos** de la aplicación (HTML, JS, CSS, íconos) para que abra sin red. Nunca cachea respuestas de `/api`. Se versiona para que una actualización no deje una app vieja con la cola nueva.
- **Catálogo local:** una copia de `/products/pos` en IndexedDB, refrescada en cada carga correcta. Sin ella no hay modo sin conexión. Se invalida al cambiar de sucursal o de usuario.
- **Estado de conexión:** indicador en el POS ("En línea / Sin conexión · N pendientes"), detectado por el fallo real de un cobro o de una consulta ligera a la API, no por `navigator.onLine`.
- **Envío:** al recuperar conexión, un proceso en segundo plano envía la cola en orden. Los avisos se muestran al cajero; los errores definitivos (rechazada por RN-OFF-001 o por tope de precio) quedan en la bandeja del administrador, nunca se pierden en silencio.
- **Voz y tiempo real:** el asistente de voz y el stream de stock se desactivan sin conexión; al volver, el stream hace su resincronización normal.

## Concurrencia y orden
- Cada venta de la cola se registra en **su propia transacción**; un lote no es atómico: si la 5.ª falla, las 4 anteriores quedan registradas y la 5.ª reporta su error.
- El orden es por `occurredAt` dentro de un dispositivo; entre dispositivos no hay orden garantizado, y no se necesita: lo que se protege es que el stock no baje de 0 y que cada venta cuente una sola vez.
- No se usa `SELECT … FOR UPDATE` + mutar entidad (regla de `CLAUDE.md`): se reutiliza el `UPDATE` atómico de stock y el de `last_activity_at`.

## Riesgos
1. **Facturación en contingencia** (alto, sin verificar): ver RN-OFF-009.
2. **Sobreventa**: la venta ya salió; el sistema solo puede avisar (RN-OFF-007). El costo es operativo, no técnico.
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
| O3 | Service worker de estáticos y manejo de versión | bajo / despliegue |
| O4 | Caja: venta tardía, aviso al cerrar con pendientes | caja |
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
5. **Alcance real:** ¿esto es para cortes cortos de internet (minutos) o para una tienda que puede pasar horas sin conexión? Cambia el tamaño de los topes y la urgencia de la contingencia DIAN.
