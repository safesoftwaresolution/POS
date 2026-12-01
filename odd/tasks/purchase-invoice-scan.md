# purchase-invoice-scan
Objetivo: subir fotos de una factura de proveedor, revisar lo que lee un modelo de visión y registrar la compra, que actualiza el inventario. Rama: `feat/purchase-invoice-scan` (desde `develop` @ `0f7d3ae`). Runner: `.\mvnw.cmd test` (backend), `npm test`, `npm run lint`, `npm run build` (frontend).

## Specs

Pedidos del usuario (texto literal):
- S1. "se quiere meter lo que tenemos en gastroflow en el inventario que es subir la foto y la foto sacar los productos que estan en la factura y al momento de subirla el modelo dectecta los productos y actualiza el inventario con respecto a lo uqe se compro de esos productos en especifico"
- S2. "Sí, poder crearlos" (productos que no existen, desde la revisión)
- S3. "Configurable por tienda" (si el costo incluye IVA)
- S4. "Sí, fuera por ahora" (cantidades decimales)
- S5. "mejor si dejemos la foto como auditoria" (reemplaza a "Sin guardar la foto")

Reglas propuestas en la conversación y aceptadas con "Sí, empieza":
- S6. Solo `ADMINISTRATOR`, todo aislado por tienda.
- S7. Revisión obligatoria: leer las fotos no modifica nada. Hasta 4 fotos por factura.
- S8. IA: modelo de visión de Groq, configurable y apagado por defecto. Antes de usarlo, confirmar qué modelo está disponible y cómo trata los datos. El texto de la imagen son datos, nunca instrucciones.
- S9. El sistema recuerda, por proveedor, a qué producto corresponde cada línea y cuántas unidades trae el empaque (el costo se reparte entre esas unidades).
- S10. Costo: por defecto incluye IVA; los descuentos siempre se restan. La revisión muestra la regla aplicada; cambiarla solo afecta compras nuevas.
- S11. Una cantidad decimal se marca: se convierte a una unidad entera o se excluye con aviso de que el total no coincidirá. Nunca se redondea.
- S12. Producto nuevo: nace con stock 0; categoría y precio de venta los elige el usuario (el modelo no inventa el precio de venta); código interno propuesto y editable; código de barras opcional y único en la tienda.
- S13. Confirmar es una sola operación: productos nuevos y compra se guardan juntos o no se guarda nada. Se mantiene la protección contra reenvíos y número de factura repetido.
- S14. Auditoría: almacenamiento privado en un bucket distinto del público; la foto se consulta desde la compra solo por el `ADMINISTRATOR` de esa tienda, a través del backend, sin enlaces públicos.
- S15. Se registra quién confirmó, cuándo, una huella de cada foto, lo que leyó la IA y lo confirmado.
- S16. Las fotos confirmadas deben ser las analizadas; si cambian, hay que leerlas de nuevo.
- S17. La foto se guarda solo al confirmar. Si falla la subida no se registra la compra ni sube el stock. Si falla la compra, se intenta borrar lo subido y, si ese borrado falla, queda identificado para limpiarlo.
- S18. En esta versión la aplicación no borra, ni manual ni automáticamente, las fotos de compras confirmadas.

- S19. "quiero poder activar la lectura de facturas por tienda pero desde el superadmintrador"

- S20. "me gustaria que hicieras lo del tema de proveedores que se creen los provedores si no existen" (reemplaza el supuesto de abajo)

- S21. "Sí, impleméntala" (elección obligatoria entre multiplicar o no cuando la línea menciona un empaque)
Supuesto (no conversado): el proveedor se elige entre los existentes; crear proveedores desde la revisión queda fuera.

## Tasks
| ID | Specs | Trabajo | Ruta | Estado | Commit / evidencia |
| --- | --- | --- | --- | --- | --- |
| T1 | S1, S6-S8 | Módulo `purchaseimports`: puerto lector + adaptador Groq, validación de fotos, borrador con alertas, `POST` de lectura | inline | hecha | `d1281ea`; backend 1371 pruebas, 0 fallos, 1 omitida |
| T2 | S1, S9, S11 | Sugerencia de proveedor y productos, equivalencias por proveedor (migración), aviso de factura repetida | inline | hecha (las equivalencias se guardan en T4) | commit de T2; 38 pruebas relacionadas, 0 fallos |
| T3 | S14, S17, S18 | Almacenamiento privado en `storage` (bucket aparte, sin URL pública) | inline | hecha | commit de T3; PrivateStorageServiceImplTest 5 pruebas, 0 fallos |
| T4 | S2, S3, S10, S12, S13, S15-S17 | Confirmación atómica, regla de IVA por tienda, registro de auditoría y descarga autenticada | inline | hecha | commit de T4 + fix `5e33c05` (stock perdido con un producto repetido, error previo en `registerPurchase`); backend 1409 pruebas, 0 fallos, 1 omitida; esquema migrado validado |
| T5 | S1-S3, S7, S10-S12, S14 | Frontend: fotos, tabla de revisión, creación de productos, consulta de la foto | inline | hecha | `525beaa` y `79b0aaf`; frontend lint sin avisos, 236 pruebas, build OK; flujo recorrido en el navegador con lector y almacenamiento simulados |
| T6 | todas | Docs (spec del módulo, esquema, seguridad, despliegue, roadmap) y verificación completa | inline | hecha | docs + verificación independiente (5 bloqueos) y un lote de correcciones; backend 1416 pruebas, 0 fallos, 1 omitida; frontend 244 pruebas, lint sin avisos, build OK. Segunda ronda `d096800` (visibilidad por fila y descuentos iguales): 247 pruebas, lint sin avisos, build OK; sin nueva verificación independiente ni recorrido en el navegador |
| T7 | S19 | Activación por local desde el back office (V52), aplicada en el backend; apagada por defecto. Rama `feat/invoice-reading-per-store` (desde `develop` @ `b0a5745`) | inline | hecha | backend 1450 pruebas, 0 fallos, 1 omitida; frontend 249 pruebas, lint sin avisos, build OK; activar y desactivar probado en el navegador como SUPER_ADMIN |
| T8 | S20 | Crear el proveedor al confirmar si no existe | inline | hecha | commit de T8 |
| T9 | S21 | Elección obligatoria de empaque en la revisión | inline | hecha | frontend 275 pruebas, lint sin avisos, build OK; probado en el navegador con lectura simulada |

Diseño base:
- Módulo nuevo `com.sciencebot.pos.purchaseimports` que solo usa Facades (`purchases`, `products`, `suppliers`, `categories`, `storage`). La compra se registra con `PurchaseFacade.registerPurchase`: no hay otra vía de mover stock.
- Las llamadas a Groq y a R2 van fuera de transacciones, con `OutboundHttp` (Groq).
- La siguiente migración libre al empezar es `V49`; revisar `main` y `develop` antes de commitear.

Riesgo: 1 (migraciones y fotos persistidas), 2 (almacenamiento privado, permisos, aislamiento, clave de proveedor), 3 (config y contratos nuevos, cambio en `StorageFacade`), 5 (variables de despliegue). T3 y T4 van en commits propios.

Entrega: commits locales por unidad de trabajo. Sin push ni PR. Estrategia `ask-on-risk`: el reparto en PRs se decide cuando el usuario quiera abrirlos.

En paralelo: la sesión "Revisar la privacidad de los documentos de tiendas" puede tocar `storage`.

Pendiente: espejo en Engram (`odd/purchase-invoice-scan/tasks`); el servidor no conectó en esta sesión.

## Log
- L9 (2026-11-30): "Sí, impleméntala".
- L8 (2026-11-30): "me gustaria que hicieras lo del tema de proveedores que se creen los provedores si no existen" + duda sobre empaques ("x100", "x50 und"), pendiente de decisión.
- L7 (2026-11-30): Maven omite las clases de prueba anidadas en la batería completa; las pruebas de permisos de la auditoría no corrían allí. Separadas en clases normales.
- L6 (2026-11-30): "quiero poder activar la lectura de facturas por tienda pero desde el superadmintrador" (añade S19, T7). Riesgo: 2 (permisos), 3 (contratos), 1 (V52 añade columna).
- L5 (2026-11-30): la verificación independiente bloqueó por: eliminar tiendas fallaba con las tablas nuevas; el tiempo de espera de 90 s se ignoraba; un descuento de línea se perdía y uno general se restaba dos veces; se podía confirmar un producto invisible; una regla de costo vacía se guardaba como "sin IVA". Corregidos. Decisión provisional, pendiente del usuario: una tienda con fotos de auditoría no se puede eliminar (conserva S18).
- L4 (2026-11-30): "Sí, empieza"
- L3 (2026-11-30): "mejor si dejemos la foto como auditoria" (cambia S5; añade S14-S18).
- L2 (2026-11-30): "Sí, poder crearlos" → "Configurable por tienda" → "Sí, fuera por ahora" → "Sin guardar la foto"
- L1 (2026-11-30): "oye mira me gustaria hacer una cosa con respecto al inventario, por ejemplo se quiere meter lo que tenemos en gastroflow en el inventario que es subir la foto y la foto sacar los productos que estan en la factura y al momento de subirla el modelo dectecta los productos y actualiza el inventario con respecto a lo uqe se compro de esos productos en especifico me entiendes la idea"
