# Módulo purchaseimports: compras desde fotos de factura

Lee las fotos de una factura de proveedor y devuelve un borrador para revisar. Apagado por defecto.

## Reglas
- **RN-PIM-001** — Solo `ADMINISTRATOR`, siempre con un local activo.
- **RN-PIM-002** — Leer no escribe nada: ni compra, ni inventario, ni foto.
- **RN-PIM-003** — De 1 a 4 fotos JPG, PNG o WebP; 5 MB cada una y 9 MB en total. El tipo se detecta por el contenido.
- **RN-PIM-004** — La respuesta del modelo es texto no confiable: se limpia, se acota (200 líneas) y lo que no se lea con certeza queda en `null`. Un número enviado como texto no se interpreta.
- **RN-PIM-005** — Una cantidad con decimales nunca se redondea: la línea se marca (`wholeQuantity=false`).
- **RN-PIM-006** — El modelo por defecto admite 3 imágenes por petición. La cuarta se lee en una segunda petición; los totales salen de la última parte y se avisa para revisar líneas repetidas.

- **RN-PIM-007** — Proveedor: se sugiere por NIT (tolera el dígito de verificación) o por nombre igual, solo entre los activos. Un proveedor elegido debe ser del local.
- **RN-PIM-008** — Producto: solo se preselecciona una equivalencia recordada (por local, proveedor y descripción sin tildes, mayúsculas ni signos) o un nombre exacto y único. Los parecidos (hasta 3) son candidatos que la persona elige. Una equivalencia a un producto inactivo se ignora.
- **RN-PIM-009** — Se avisa si ya hay una compra del mismo proveedor con ese número de factura (sin distinguir espacios ni mayúsculas).

Las equivalencias (`purchase_line_aliases`, migración `V49`) se guardan al confirmar la compra.

## API
`POST /api/v1/purchase-imports/read` (`multipart/form-data`, campo `photos` repetido). Responde `InvoiceDraftDto` con `Cache-Control: no-store`: proveedor, número, fecha, totales, líneas, alertas y la huella SHA-256 de cada foto.

`POST /api/v1/purchase-imports/match` (JSON `MatchInvoiceCommand`) devuelve `InvoiceMatchDto`: proveedor, compra duplicada y, por línea, producto preseleccionado, unidades por empaque y candidatos. No guarda nada.

| Estado | Causa |
| --- | --- |
| 400 | Fotos inválidas o el documento no es una factura |
| 403 | Rol distinto de `ADMINISTRATOR` |
| 503 | El proveedor no está configurado, falló o respondió algo ilegible |

Con la función apagada no existe el endpoint.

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
