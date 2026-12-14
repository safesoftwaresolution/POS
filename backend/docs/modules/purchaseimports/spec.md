# Módulo purchaseimports: compras desde fotos de factura

Lee las fotos de una factura de proveedor y devuelve un borrador para revisar. Apagado por defecto.

## Reglas
- **RN-PIM-001** — Solo `ADMINISTRATOR`, siempre con un local activo.
- **RN-PIM-021** — Doble condición: el interruptor del servidor (`PURCHASE_IMPORTS_ENABLED`) y la activación del local, que solo cambia el `SUPER_ADMIN` (apagada por defecto, `V55`). Sin activación, leer, emparejar, confirmar y la regla de costo responden 403; la auditoría ya guardada se sigue consultando. El `SUPER_ADMIN` puede activar locales con el interruptor apagado.
- **RN-PIM-002** — Leer no escribe nada: ni compra, ni inventario, ni foto.
- **RN-PIM-003** — De 1 a 4 fotos JPG, PNG o WebP; 5 MB cada una y 9 MB en total. El tipo se detecta por el contenido.
- **RN-PIM-004** — La respuesta del modelo es texto no confiable: se limpia, se acota (200 líneas) y lo que no se lea con certeza queda en `null`. Un número enviado como texto no se interpreta.
- **RN-PIM-005** — Una cantidad con decimales nunca se redondea: la línea se marca (`wholeQuantity=false`).
- **RN-PIM-006** — El modelo por defecto admite 3 imágenes por petición. La cuarta se lee en una segunda petición; los totales salen de la última parte y se avisa para revisar líneas repetidas.

- **RN-PIM-007** — Proveedor: se sugiere por NIT (tolera el dígito de verificación) o por nombre igual, solo entre los activos. Un proveedor elegido debe ser del local.
- **RN-PIM-008** — Producto: solo se preselecciona una equivalencia recordada (por local, proveedor y descripción sin tildes, mayúsculas ni signos) o un nombre exacto y único. Los parecidos (hasta 3) son candidatos que la persona elige. Una equivalencia a un producto inactivo se ignora.
- **RN-PIM-009** — Se avisa si ya hay una compra del mismo proveedor con ese número de factura (sin distinguir espacios ni mayúsculas).
- **RN-PIM-022** — Si el proveedor no existe, la revisión lo propone con el nombre y NIT leídos (`newSupplier` en lugar de `supplierId`). Se crea dentro de la misma transacción de la compra. Si ya hay uno, activo o no, con ese NIT (tolera el dígito de verificación) o ese nombre, se responde 409 y no se crea.
- **RN-PIM-023** — Si la descripción menciona un empaque (`X 50 UND`, `/12UND`, `X100`; no pesos ni volúmenes), la revisión muestra las dos lecturas (no multiplicar o multiplicar) y no se puede confirmar sin elegir. Solo una equivalencia recordada del proveedor la trae elegida; un nombre idéntico no. La detección es una pista de la pantalla: el campo de unidades por empaque admite otro número.
- **RN-PIM-024** — La revisión muestra el costo por unidad que se guardará (`/costs`, misma cuenta que la confirmación). Una línea que todavía no se puede calcular queda sin costo; con descuento general, ninguna se calcula mientras falte el valor de una línea incluida.
- **RN-PIM-025** — El precio de venta lo escribe siempre la persona. En un producto existente solo cambia con `newSalePrice`; si se envía en una línea, vale para todas las líneas de ese producto (dos valores distintos se rechazan, y en una línea excluida también se rechaza). El precio resultante no puede quedar por debajo del costo de ninguna: se comprueba antes de subir las fotos y el cambio va en la transacción de la compra.
- **RN-PIM-026** — La revisión va por pasos: foto, líneas y precios. Una línea está por revisar mientras le falte producto, categoría, empaque o un dato; si la lectura le puso un aviso, además hasta que la persona la marque. No se pasa a los precios con líneas pendientes. Las listas se muestran en una fila y se pueden abrir.
- **RN-PIM-010** — Confirmar es todo o nada: productos nuevos, compra (única vía que sube stock, `PurchaseFacade`), equivalencias y auditoría van en una transacción. Las fotos se suben antes y fuera de ella.
- **RN-PIM-011** — La lectura va firmada (`readingToken`, HMAC, 24 h, ligada al local). Las fotos confirmadas deben tener las mismas huellas SHA-256 y el mismo orden; leer no guarda nada.
- **RN-PIM-012** — Producto nuevo: nace con stock 0 y costo calculado; código interno, nombre, categoría y precio de venta (no menor que el costo) los envía la persona. Su IVA es el de la línea.
- **RN-PIM-013** — Cantidades y unidades por empaque deben ser enteras: una fracción se rechaza, no se trunca. Una línea excluida no entra al inventario.
- **RN-PIM-014** — Costo unitario = (valor de la línea − su descuento − su parte del descuento general) llevado a la regla del local (con o sin IVA) ÷ (cantidad × unidades por empaque), redondeado a 2 decimales. El descuento general se reparte en proporción, también sobre las líneas excluidas. Por el redondeo, el total de la compra puede diferir en centavos de la factura.
- **RN-PIM-015** — La regla de costo es por local (por defecto incluye IVA) y solo afecta compras nuevas. Si cambió entre la revisión y la confirmación, se responde 409.
- **RN-PIM-016** — Auditoría: quién, cuándo, regla aplicada, lo leído, lo confirmado y por foto su huella. La aplicación no la modifica ni la borra. Las fotos van al almacenamiento privado y se verifican contra su huella al descargarlas.
- **RN-PIM-017** — Si la confirmación falla, se borran las fotos subidas, solo después de comprobar que ninguna compra guardada las usa. Lo que no se pueda borrar o comprobar queda en `purchase_invoice_orphan_files` (limpieza manual).
- **RN-PIM-018** — Un local con auditorías de facturas no se puede eliminar (se suspende o inactiva). La regla de costo y las equivalencias sí se borran con el local.
- **RN-PIM-019** — Un descuento leído solo se precarga si los números muestran si ya está restado (0) o falta restarlo. Si no se puede saber, queda vacío y la revisión no se puede confirmar hasta escribirlo.
- **RN-PIM-020** — No se confirma una línea cuyo producto no se pueda mostrar en pantalla.
- Cambiar la regla de costo exige `costIncludesTax`; si falta o está mal escrito se responde 400. Reenviar una `Idempotency-Key` ya usada por una factura confirmada devuelve esa compra, aunque el contenido nuevo sea otro.
- Límites conocidos: dos confirmaciones simultáneas con claves distintas y el mismo número escrito de otra forma (`FE 1` y `fe1`) podrían guardarse ambas; una caída del proceso durante la subida puede dejar archivos sin registrar.

Tablas: `purchase_line_aliases` (`V52`); `purchase_import_settings`, `purchase_invoice_audits`, `purchase_invoice_photos` y `purchase_invoice_orphan_files` (`V53`).

**Productos por peso**: una línea asociada a un producto por peso se rechaza ("X se vende por peso: regístralo en Compras"): la foto lee unidades y ese producto cuenta gramos (`../products/weighed-products.md`).

## API
`POST /api/v1/purchase-imports/read` (`multipart/form-data`, campo `photos` repetido). Responde `InvoiceDraftDto` con `Cache-Control: no-store`: proveedor, número, fecha, totales, líneas, alertas y la huella SHA-256 de cada foto.

`POST /api/v1/purchase-imports/match` (JSON `MatchInvoiceCommand`) devuelve `InvoiceMatchDto`: proveedor, compra duplicada y, por línea, producto preseleccionado, unidades por empaque y candidatos. No guarda nada.
`POST /api/v1/purchase-imports/costs` (JSON `InvoiceCostsCommand`: `amountsIncludeTax`, `invoiceDiscount`, `items`) devuelve `InvoiceCostsDto`: la regla aplicada, `unitCosts` (uno por línea o `null`) y `total`, con la misma suma de la compra (`null` mientras falte el costo de una línea que entra). No guarda nada.
`POST /api/v1/purchase-imports/confirm` (`multipart/form-data`: parte `invoice` JSON `ConfirmInvoiceCommand` y las partes `photos`; header `Idempotency-Key`) responde 201 con la compra. `GET`/`PUT /api/v1/purchase-imports/settings` leen y cambian la regla de costo.

Auditoría (disponible aunque la lectura esté apagada): `GET /api/v1/purchase-invoices/{purchaseId}` y `GET /api/v1/purchase-invoices/{purchaseId}/photos/{position}`.

| Estado | Causa |
| --- | --- |
| 400 | Fotos inválidas o el documento no es una factura |
| 403 | Rol distinto de `ADMINISTRATOR` |
| 404 | La compra no tiene fotos o es de otro local |
| 409 | Factura ya registrada, regla de costo cambiada, clave de idempotencia usada o almacenamiento privado no disponible |
| 503 | El proveedor no está configurado, falló o respondió algo ilegible |

Con la función apagada no existe el endpoint.

`GET`/`PUT /api/v1/backoffice/stores/{storeId}/invoice-reading` (`SUPER_ADMIN`; `{ "enabled": true }`) responde `{ enabled, serverEnabled }`; local inexistente 404 y `enabled` ausente 400. En el back office es el botón «Lectura de facturas con IA» de cada local. El cambio solo queda en el log.

## Pantalla (Inventario)
«Ingresar con foto» aparece solo con la función encendida. Pasos: **foto**; **líneas** (datos de la factura, contador de listas, filtro de pendientes y categoría para varios productos nuevos); **precios** (regla de costo, una fila por línea con costo, precio actual, precio de venta y ganancia sobre el costo, y el total de la factura frente al que se registrará). El código interno y el de barras quedan plegados. La revisión nunca preselecciona un parecido, bloquea la confirmación mientras falte algo y muestra junto a los botones lo que impide avanzar, incluida una factura repetida. La revisión no se guarda: cerrar el diálogo la descarta. Las fotos se reducen en el navegador a 2000 px. «Facturas con foto» lista esas compras (`GET /api/v1/purchase-invoices`) y muestra las fotos descargadas con la sesión.

## Configuración
| Variable | Por defecto | Uso |
| --- | --- | --- |
| `PURCHASE_IMPORTS_ENABLED` | `false` | Enciende la función |
| `PURCHASE_IMPORTS_GROQ_API_KEY` | `GROQ_API_KEY` | Clave del proveedor |
| `PURCHASE_IMPORTS_MODEL` | `qwen/qwen3.8-27b` | Modelo de visión |

## Proveedor de IA y datos
Verificado el 2026-11-30 en la documentación de Groq ([visión](https://console.groq.com/docs/vision), [datos](https://console.groq.com/docs/your-data), [deprecaciones](https://console.groq.com/docs/deprecations)):
- `qwen/qwen3.8-27b` es el modelo de visión recomendado y no tiene fecha de retiro publicada. La página no dice si es de producción o de prueba.
- Admite 3 imágenes por petición y modo JSON con imágenes. El límite de tamaño publicado (20 MB) habla de imágenes por URL; para base64 falta confirmarlo.
- Por defecto no conserva entradas ni respuestas, salvo registros temporales (hasta 30 días) para fallas o abuso. Se puede activar *Zero Data Retention* en *Data Controls*.
- La página de datos no dice nada sobre entrenamiento con datos de clientes: revisarlo en los términos antes de usar facturas reales.

No se ha probado contra el proveedor real; las pruebas usan respuestas simuladas.
