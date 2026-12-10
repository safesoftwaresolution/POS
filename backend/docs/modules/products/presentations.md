<!-- spec-version: 0.2 (fase 1 implementada) | last-updated: 2026-12-08 -->
# Módulo: Productos — Presentaciones (paquete y unidad)

> **Estado: spec aprobada; fases 1 y 2 implementadas (`V58`, `V59`):** presentaciones (CRUD), venta y devolución por presentación, reportes en unidades y catálogo del POS con presentaciones. Pendiente solo la pregunta 1 (código DIAN propio del paquete); la línea de factura ya funciona con `94`. Compras por presentación y POS implementados. Complementa `spec.md` (productos); los cambios que toquen ventas, compras y facturación se reflejarán también en sus specs al implementar.

## Problema
Un mismo producto se vende de dos formas: el **paquete** (p. ej. 20 unidades) y la **unidad suelta**. Hoy cada producto tiene un solo stock, un solo precio y un solo código de barras, así que hay que elegir entre dos productos con stock separado (vender un paquete no baja el stock suelto) o vender todo por unidad. El local **abre los paquetes y vende sueltas las unidades**, por lo que el stock tiene que ser uno solo.

## Decisión de diseño
- **El stock se guarda siempre en la unidad más pequeña** (la suelta), en `products.quantity_available`, como hoy.
- Un producto tiene su **presentación base** ("Unidad", factor 1), que es el producto tal como existe hoy, y puede tener **presentaciones adicionales** (p. ej. "Paquete x20", factor 20), cada una con su precio, su código de barras y su unidad de medida DIAN.
- **No existe la acción "abrir paquete"**: vender 5 sueltas descuenta 5 unidades del mismo stock. Con 60 unidades hay 3 paquetes; tras vender 5 sueltas quedan 55 (2 paquetes y 15 sueltas).
- Una presentación **no tiene stock propio**: lo que se puede vender de ella es `floor(stock / factor)`.

## Dependencias
- **Requiere**: products (stock y atomicidad), categories (sin cambios).
- **Requerido por**: sales, purchases, inventory, billing, reports, frontend POS.

## Reglas de Negocio

### RN-PRES-001 — La Presentación Base es el Producto Actual
- La presentación base (factor 1) no se almacena aparte: son el precio, el código de barras y la unidad DIAN que ya tiene `products`. Los productos existentes **no cambian** y siguen vendiéndose como hoy.
- Solo las presentaciones adicionales viven en `product_presentations`.

### RN-PRES-002 — Presentación Adicional
- Campos: `name` (obligatorio, máx. 60), `units_per_presentation` (entero **≥ 2**), `sale_price` (≥ 0), `barcode` (opcional), `unit_measure_code` DIAN (opcional), `active`.
- Máximo **5** presentaciones adicionales activas por producto.
- `barcode` es único **por tienda y entre productos y presentaciones** (se amplía RN-PROD-002: no puede repetirse ni contra el código de barras de un producto).
- Precio mínimo propuesto: `sale_price >= purchase_price × units_per_presentation` (extiende RN-PROD-001; evita vender el paquete por debajo del costo de sus unidades).

### RN-PRES-003 — Stock y Atomicidad
- Vender, devolver o comprar `q` de una presentación mueve `q × units_per_presentation` **unidades** con el mismo `UPDATE` atómico condicionado de `adjustStock`. No se reimplementa el bloqueo: solo cambia el delta.
- Sin unidades suficientes → mismo rechazo que hoy (`No hay suficiente stock`), sin dejar el stock negativo. La carrera "queda 1" sigue resuelta por la base de datos.
- Dos líneas del mismo producto en una venta (unidad y paquete) se validan **sumando sus unidades**, no por separado.

### RN-PRES-004 — Línea de Venta
- La línea guarda: `presentation_id` (nullable: null = base), `presentation_name` (copia, para que renombrar no altere el historial), `quantity` (cantidad **en la presentación vendida**, lo que se factura), `units` (unidades descontadas = `quantity × factor`) y `unit_price` (el de esa presentación).
- Los precios los pone siempre el servidor desde el catálogo; el cliente solo manda `productId`, `presentationId` opcional y cantidad.
- Reportes de unidades vendidas (más vendidos, rentabilidad, stock bajo) usan **`units`**, nunca `quantity`.

### RN-PRES-005 — Devoluciones
- Se devuelve **en la presentación en que se vendió**: lo devolvible de una línea se mide en su `quantity` y repone `quantity_devuelta × factor` unidades.
- No se recomponen paquetes: si se vendió un paquete y se devuelve, vuelven sus unidades al stock suelto. *(Ver pregunta abierta 2.)*

### RN-PRES-006 — Compras
- Una línea de compra puede ser por presentación: entran `q × factor` unidades al stock.
- El costo se guarda **por unidad base**: `purchase_price = costo_presentación ÷ factor`. `purchase_items` conserva presentación y cantidad originales para la trazabilidad de la factura del proveedor.
- Implementado (`V59`): `quantity` son paquetes y `unitCost` el costo de UN paquete; `units = quantity × factor` entra al stock (y al lote si hay vencimiento); el subtotal y el total de la compra siguen siendo lo que cobra el proveedor. Solo presentaciones activas del mismo producto.
- Riesgo de redondeo: `purchase_price` tiene 2 decimales. Un paquete de 10.000 entre 3 unidades pierde precisión; se acepta la regla de 2 decimales y se documenta. *(Ver pregunta abierta 3.)*

### RN-PRES-007 — Facturación Electrónica (DIAN)
- La línea de la factura es **la presentación vendida**: descripción "Producto — Paquete x20", cantidad en presentaciones, precio unitario del paquete y su `unit_measure_code`. `sale_items.unit_measure_code` ya existe; hoy cae a `94` (unidad) cuando está vacío.
- El código DIAN de "paquete" debe validarse contra Alegra en sandbox antes de usarlo en producción. *(Ver pregunta abierta 1.)*
- Notas crédito/débito siguen la línea original (misma presentación y precio).
- Verificado (sin cambios de código): la línea de venta ya guarda el nombre "Producto — Presentación", la cantidad en presentaciones, el precio del paquete y su `unit_measure_code`; `BillingCanonicalMapper` los pasa tal cual a la factura (`BillingCanonicalMapperTest`). Sin código propio, la línea sale como unidad estándar `94`: el total es correcto y la factura dice "1 unidad de Chicles — Paquete x20". No se envía un código de paquete hasta validarlo en sandbox; la pantalla de presentaciones no lo pide.

### RN-PRES-008 — Inventario, Lotes y Alertas
- Kardex, conteos, lotes (FEFO) y alerta de stock bajo trabajan **en unidades base**; no cambian.
- Un movimiento de inventario por presentación se registra en unidades, con la presentación en el motivo.

### RN-PRES-009 — Caja
- Sin cambios: el efectivo esperado suma los totales de venta, que ya incluyen el precio de la presentación.

## Requerimientos Funcionales

### RF-PRES-001 — Gestionar Presentaciones (`ADMINISTRATOR`, `SUPERVISOR`)
- Crear, editar, desactivar y listar las presentaciones de un producto. Desactivar no borra las ventas históricas.
- También se pueden agregar **al crear el producto**: el formulario las guarda en memoria y viajan en `POST /products` (`presentations`). El producto y sus presentaciones se crean en una sola transacción: si una no cumple RN-PRES-002, no se crea nada. Después se gestionan una a una desde la edición del producto.
- El formulario de la presentación dice qué falta (nombre, 2 unidades o más, precio) en vez de solo deshabilitar el botón, y no deja guardar un precio menor que el costo de sus unidades, igual que el servidor. El código de barras es opcional.

### RF-PRES-002 — Vender por Presentación en el POS
- Cada presentación activa sale en la grilla como **un ítem propio** (tarjeta "Paquete" con su nombre y su precio), enlazado a su producto: tocarlo vende esa presentación y descuenta del mismo stock. Así se vende sin código de barras propio. El buscador la encuentra por el nombre o el código del producto y por los suyos.
- Solo la tarjeta del producto muestra el stock, en unidades sueltas. La del paquete no muestra stock: dice **"Agotado"** cuando el stock no alcanza para uno.
- Cada presentación se agrega como **línea propia** del ticket (la unidad y el paquete son líneas distintas).
- Escanear el código de barras de una presentación agrega esa presentación.
- Una presentación se bloquea cuando `stock < factor`, con aviso. El aviso de stock en vivo (SSE) sigue enviando **unidades**; el POS recalcula si alcanza para un paquete.
- La validación de "no alcanza" se hace por producto, sumando las unidades de todas sus líneas.

### RF-PRES-003 — Comprar por Presentación
- En la compra se elige la presentación; el sistema calcula las unidades que entran y el costo por unidad.

## API (propuesta, compatible hacia atrás)

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/v1/products/{id}/presentations` | ADMIN, SUPERVISOR | Lista presentaciones adicionales |
| POST | `/api/v1/products/{id}/presentations` | ADMIN, SUPERVISOR | Crea una presentación |
| PUT | `/api/v1/products/{id}/presentations/{presentationId}` | ADMIN, SUPERVISOR | Edita |
| PATCH | `/api/v1/products/{id}/presentations/{presentationId}/status` | ADMIN, SUPERVISOR | Activa o desactiva |

- `POST /products` acepta `presentations` opcional (lista de `SavePresentationCommand`) para crearlas junto con el producto (RF-PRES-001).
- `GET /products/pos` añade `presentations: [{ id, name, unitsPerPresentation, salePrice, barcode }]` (solo activas). Es un campo nuevo: los consumidores actuales lo ignoran.
- La línea de venta (`SaleItemCommand`) añade `presentationId` **opcional**: sin él, el comportamiento es el de hoy. Lo mismo la línea de compra.

## Modelo de Datos (migración `V58`; compras en `V59`)

**Tabla `product_presentations` (nueva):** `id`, `store_id`, `product_id`, `name`, `units_per_presentation`, `sale_price`, `barcode` (nullable), `unit_measure_code` (nullable), `active`, `created_at`, `updated_at`. Índice `(store_id, product_id)`; único `(store_id, barcode)` (los nulos no chocan). Sin `CHECK … IN` (bug de H2); las reglas se validan en Java.

**Columnas nuevas:**
- `sale_items`: `presentation_id` NULL, `presentation_name` NULL, `units` INT. **Backfill `units = quantity`** y luego `NOT NULL`.
- `sale_return_items`: `units` INT, backfill desde la línea de venta.
- `purchase_items`: `presentation_id` NULL, `presentation_name` NULL, `units` INT (backfill `units = quantity`). **Se mueve a `V59` (fase 2)**: añadir esas columnas antes de que el código las use dejaría una columna NOT NULL sin escribir.

La migración es **aditiva**: no cambia ni borra datos existentes. El backfill es el único paso que escribe sobre datos existentes y debe probarse en H2 y PostgreSQL.

## Riesgos (alto, según el protocolo del proyecto)
1. **Migración con backfill** de tablas de ventas y compras (datos existentes).
2. **Contrato consumido**: línea de venta y de compra, `GET /products/pos`, factura DIAN. Todos los cambios son campos opcionales con comportamiento actual por defecto.
3. **Reportes**: toda consulta que sume `sale_items.quantity` como unidades debe pasar a `units`. Hay que auditarlas una a una (`ReportDaoJdbc`, finanzas, stock bajo).
4. **Concurrencia**: el descuento sigue siendo el `UPDATE` atómico, pero el delta ahora es `q × factor`; hay que repetir el test de concurrencia con presentaciones.
5. **Facturación**: el código DIAN del paquete sin validar puede rechazar facturas.

## Fases propuestas
- **P1 — Backend base**: `V58`, presentaciones (CRUD), venta y devolución por presentación, reportes en `units`. Tests: atomicidad con factor, suma por producto, preservación del comportamiento sin presentación.
- **P2 — Compras y factura**: compra por presentación y costo por unidad; línea DIAN con la presentación (validar en sandbox).
- **P3 — POS**: tarjetas, escaneo por presentación, avisos con unidades, compras en el frontend.

**Fuera de alcance (por ahora):** cantidades decimales (venta a granel), varios niveles (caja de 10 paquetes), asistente de voz por presentación (solo venderá la unidad base), conversión automática de stock al "armar" paquetes.

## Decisiones tomadas al aprobar la spec
Las propuestas de las preguntas 2, 3 y 4 quedaron **aprobadas y aplicadas**: las unidades de un paquete devuelto vuelven al stock suelto; `purchase_price` mantiene 2 decimales; el precio de un paquete no puede ser menor que el costo de sus unidades (400). Queda abierta la 1.

## Preguntas abiertas
1. **¿Qué unidad de medida DIAN lleva el paquete?** Queda opcional por presentación (hoy `94` si está vacío). Pendiente: probar en sandbox de Alegra un código de paquete (candidato `XPK`, no confirmado) antes de habilitarlo en la pantalla.
2. **Devolución de un paquete ya abierto:** ¿se acepta que vuelvan las unidades al stock suelto (propuesta) o se limita a paquetes cerrados?
3. **Costo por unidad con decimales:** ¿alcanza con 2 decimales o hace falta más precisión en `purchase_price`?
4. **Precio mínimo del paquete:** ¿se bloquea por debajo del costo de sus unidades (propuesta) o solo se avisa?
