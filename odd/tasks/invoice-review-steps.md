# invoice-review-steps
Objetivo (etapa 2): que revisar una factura larga no pierda ni canse a la persona. Rama: `feat/invoice-reading-per-store`. Antecedente: `invoice-review-prices.md`. Runner: `.\mvnw.cmd test` (backend), `npm test`, `npm run lint`, `npm run build` (frontend).

## Specs

Pedidos del usuario (texto literal):
- S1. "siento que hay muchas cosas y las personas se pueden perder o no entenderian bien el flujo o el proceso"
- S2. "si por ejemplo una factura tiene muchos productos, siento que la personas se perderia o se cansaria con el tema de hacer eso"
- S3. "ya probe con una factura vamos con lo de revison por pasos"

Propuesta presentada y aceptada con S3:
- S4. Pasos visibles: foto, líneas y precios.
- S5. Contador de líneas listas y por revisar, con filtro de pendientes. Las listas quedan en una fila compacta que se puede abrir; las dudosas, desplegadas con el motivo. Una línea con aviso de la lectura no cuenta como lista hasta que la persona la marque.
- S6. Categoría para varios productos nuevos a la vez.
- S7. Paso final con una tabla de precios (costo, precio actual, precio nuevo y ganancia), con las pérdidas resaltadas y corregibles ahí mismo, y el total de la factura frente al total que se registrará.
- S8. La regla de costo sale del encabezado de la revisión y el código interno queda oculto (siguen visibles y editables bajo demanda o en el paso final).

Se conservan las reglas ya vigentes (precio siempre a mano, nada se guarda antes de confirmar). Fuera de esta etapa: guardar el total real de la factura y guardar el borrador de la revisión.

## Tasks
| ID | Specs | Trabajo | Ruta | Estado | Commit / evidencia |
| --- | --- | --- | --- | --- | --- |
| T1 | S5, S6 | Lógica de pasos y pendientes, con pruebas | inline | hecha | `362078f`; backend 1462 pruebas (1 omitida) y frontend, 0 fallos |
| T2 | S7 | `total` en la respuesta de `/costs` | inline | hecha | `5c7a674`; backend 1462 pruebas (1 omitida) y frontend, 0 fallos |
| T3 | S4-S8 | Pantalla por pasos, con prueba del recorrido | inline | hecha | `362078f`; backend 1462 pruebas (1 omitida) y frontend, 0 fallos |
| T4 | S4-S8 | Spec del módulo y verificación | inline | hecha | commit de documentación; backend 1462 pruebas (1 omitida) y frontend, 0 fallos |

Commits aprobados por el usuario; sin push. Espejo en Engram pendiente: el servidor no conectó.

## Log
- L1. "ya probe con una factura vamos con lo de revison por pasos"
- L2. "Haz commit de los cambios del árbol de trabajo con un mensaje adecuado."
