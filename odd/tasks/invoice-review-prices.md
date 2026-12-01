# invoice-review-prices
Objetivo (etapa 1): en la revisión de una factura leída de fotos, ver el costo por unidad y poner o corregir a mano el precio de venta, para que la factura no quede bloqueada. Rama: `feat/invoice-reading-per-store`. Runner: `.\mvnw.cmd test` (backend), `npm test`, `npm run lint`, `npm run build` (frontend).

## Specs

Pedidos del usuario (texto literal):
- S1. "lo del precio de los productos, con el valor unitario, pero que quede el valor de la compra"
- S2. "Siempre a mano" (precio de venta)
- S3. "sí, empieza con la primera etapa"

Alcance de la etapa 1 propuesto y aceptado con S3:
- S4. La revisión muestra el costo por unidad calculado por el backend, igual al que se guardará.
- S5. Producto nuevo: el precio de venta empieza vacío; se ve la ganancia y se avisa de inmediato si queda por debajo del costo.
- S6. Producto existente: se ven el costo anterior, el nuevo y el precio de venta actual. El precio solo cambia si la persona lo edita. Si el costo nuevo lo supera, se corrige en la misma revisión antes de confirmar.

Fuera de esta etapa: revisión por pasos y guardar el total real de la factura.

## Tasks
| ID | Specs | Trabajo | Ruta | Estado | Commit / evidencia |
| --- | --- | --- | --- | --- | --- |
| T1 | S4 | `POST /api/v1/purchase-imports/costs`: costos por línea sin escribir nada | inline | hecha | `e376641` (backend), `a5794b6` (frontend); backend completo y npm test, 0 fallos |
| T2 | S6 | `newSalePrice` por línea al confirmar; cambia el precio en la misma transacción | inline | hecha | `e376641` (backend), `a5794b6` (frontend); backend completo y npm test, 0 fallos |
| T3 | S4-S6 | Revisión: costo, ganancia, precio y avisos | inline | hecha | `e376641` (backend), `a5794b6` (frontend); backend completo y npm test, 0 fallos |
| T4 | S4-S6 | Spec del módulo y verificación completa | inline | hecha | commit de documentación; backend completo y npm test, 0 fallos |

Commits aprobados por el usuario; sin push. Espejo en Engram pendiente: el servidor no conectó.

## Log
- L1. "sí, empieza con la primera etapa"
- L2. Verificador independiente: S1-S6 cumplidos (S3: solo etapa 1); un bloqueo (precio en línea excluida, ignorado) corregido con prueba.
- L3. "Haz commit de los cambios del árbol de trabajo con un mensaje adecuado."
