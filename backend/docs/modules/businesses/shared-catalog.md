<!-- spec-version: 0.1 (propuesta, sin implementar) | last-updated: 2026-12-09 -->
# Módulo: Businesses — Fase 2: catálogo compartido con stock por sucursal

> Integra un borrador paralelo (rama `claude/branch-statistics-access-sa9zs6`, `fase2-diseno.md`): del que se toman `price_mode` y el flujo de traslados con recepción. Ese borrador partía de una base anterior a las presentaciones y proponía propagar también el costo de compra; aquí se conserva el costo por sucursal.

> **Estado: propuesta para aprobar. No hay código.** Complementa `spec.md` (negocios, fase 1) y `../products/spec.md`. Cualquier cambio de modelo aquí toca datos existentes y el aislamiento por tienda: no se implementa sin aprobación explícita de esta spec.

## Objetivo
Un negocio con varias sucursales puede trabajar en uno de dos modos, **elegido por el `SUPER_ADMIN`** (nunca por el dueño ni por la sucursal):

- **`INDEPENDENT` (hoy):** cada sucursal tiene sus propios productos, precios y stock. No cambia nada.
- **`SHARED`:** el negocio tiene **un solo catálogo** (nombre, categoría, precios, código de barras, impuesto, imagen y presentaciones) y **cada sucursal lleva su propio stock** del mismo producto. El dueño ve el stock de todas las sucursales juntas y puede mover mercancía de una a otra.

El campo ya existe: `businesses.catalog_mode` (`V45`), hoy solo acepta `INDEPENDENT` y `SHARED` responde `400`.

## Decisión de diseño: copias sincronizadas, no tabla maestra
Hay dos formas de hacerlo.

| | A. Tabla maestra + stock aparte | **B. Copias por sucursal con identidad común (propuesta)** |
|---|---|---|
| Cómo | `products` pasa a ser del negocio y el stock se mueve a una tabla `branch_stock` | Cada sucursal **conserva su fila** en `products`; una llave común las identifica como el mismo producto |
| Ventas, compras, `adjustStock`, reportes, factura | Hay que reescribirlos todos | **No cambian**: siguen operando sobre la fila de su sucursal y su `TenantContext` |
| Riesgo | Alto (re-escopar el stock atómico y todo el historial) | Medio: lo nuevo es la sincronización |
| Costo | Muy grande | Moderado |

Se propone **B**: el aislamiento por tienda, el `UPDATE` atómico de stock, los reportes y la facturación quedan intactos. Lo que se agrega es una **llave de catálogo** y la propagación de los cambios del catálogo a todas las sucursales.

Contra: los datos compartidos viven copiados (una fila por sucursal) y hay que mantenerlos iguales. Se mitiga con una sola ruta de escritura (la fachada) y una prueba de consistencia.

## Modelo de datos (migración `V60`, sin aplicar)
- `products.catalog_key` BIGINT NULL: identidad común. `NULL` = producto independiente (todo lo existente). Las filas de un mismo producto en distintas sucursales comparten el valor. Índice `(store_id, catalog_key)`, único por sucursal.
- `product_presentations.catalog_key` BIGINT NULL: igual para las presentaciones, para poder mantenerlas iguales entre sucursales.
- Secuencia o tabla `business_catalog_keys` para generar la llave (sin `CHECK … IN` ni índices parciales: H2).
- `business_audit` ya existe: se agregan las acciones `CATALOG_MODE` y `CATALOG_SYNC`.
- No se borra ni se reescribe ninguna columna existente. Los productos actuales quedan con `catalog_key = NULL`.

## Reglas de negocio
- **RN-SHC-001 (Quién lo configura):** solo `SUPER_ADMIN`, con `PATCH /api/v1/backoffice/businesses/{id}/catalog-mode`. Auditado (`CATALOG_MODE`). Mismo modo = sin cambios.
- **RN-SHC-002 (Qué es compartido):** `name`, `category`/`subcategory`, `sale_price`, `barcode`, `internal_code`, `tax_rate`, `unspsc_code`, `image_url`, `active` y las presentaciones (nombre, factor, precio, código de barras, código DIAN). **No es compartido:** `quantity_available`, `min_stock`, lotes de vencimiento, `purchase_price` (cada sucursal compra a su costo).
- **RN-SHC-003 (Una sola ruta de escritura):** en modo `SHARED`, crear o editar un producto pasa por `ProductFacade`, que aplica el cambio a **todas** las sucursales del negocio en una transacción. Un producto nuevo nace en todas las sucursales con stock 0. Nunca se edita una sola copia.
- **RN-SHC-011 (Precio por modo):** `businesses.price_mode`: `SHARED` (el precio se propaga, por defecto) o `PER_BRANCH` (cada sucursal conserva el suyo sobre el catálogo común; el resto de los campos compartidos sí se propaga). Lo fija el `SUPER_ADMIN` junto con el modo del catálogo.
- **RN-SHC-004 (Quién edita el catálogo):** en modo `SHARED`, los campos compartidos solo los cambia el dueño del negocio (`ADMINISTRATOR` dueño). Los demás roles de una sucursal ven el producto y manejan su stock, pero no el catálogo. *(Ver pregunta 2.)*
- **RN-SHC-005 (Stock):** sigue siendo por sucursal y en unidades sueltas, con el mismo `adjustStock` atómico. Vender un paquete en la sucursal B solo descuenta de B.
- **RN-SHC-006 (Código de barras):** único dentro del negocio, no solo dentro de la sucursal (si no, el escaneo en una sucursal no coincidiría con la otra). Hoy es único por tienda y se mantiene así en modo `INDEPENDENT`.
- **RN-SHC-007 (Sucursal nueva):** al agregar una sucursal a un negocio `SHARED`, se le crean todas las filas del catálogo con stock 0. Al sacar una sucursal, sus filas quedan como independientes (`catalog_key = NULL`).
- **RN-SHC-008 (Paso `INDEPENDENT` → `SHARED`):** es **alto riesgo** y nunca automático.
  1. `GET …/catalog-mode/preview?to=SHARED` (solo lectura): empareja los productos de las sucursales por código de barras (y, si no hay, por código interno), y devuelve qué se uniría, qué se crearía en cada sucursal con stock 0 y los **conflictos** (mismo código con precios o nombres distintos, códigos repetidos).
  2. Con conflictos sin resolver no se puede cambiar. El `SUPER_ADMIN` decide qué datos gana en cada uno (por defecto, los de la sucursal principal).
  3. El cambio es una transacción, deja el resumen en `business_audit` y no toca stock, ventas ni facturas anteriores.
- **RN-SHC-009 (Paso `SHARED` → `INDEPENDENT`):** seguro. Solo se deja de sincronizar: cada sucursal conserva su copia tal como está (`catalog_key` se pone en `NULL`). No se pierde nada.
- **RN-SHC-010 (Historia):** las ventas, compras y facturas ya hechas apuntan a la fila de su sucursal y no cambian. Una factura emitida conserva el nombre y el precio con que salió.

## Traslados entre sucursales (fase 2b, opcional)
Solo entre sucursales del mismo negocio `SHARED`. Un traslado **no es venta ni compra**: no genera factura ni pasa por `billing` ni `sales`. Va con recepción:
1. `POST /business/transfers` crea el traslado y descuenta el stock del origen con `adjustStock` condicional (si no alcanza, 409 y no se crea nada). La mercancía queda **en tránsito**: no cuenta en ninguna sucursal, pero sí en el stock total del negocio.
2. `POST /business/transfers/{id}/receive` lo marca recibido y suma al destino.
3. `POST /business/transfers/{id}/cancel` antes de recibir devuelve el stock al origen.
Estado y recepción se resuelven con `UPDATE … WHERE status = 'IN_TRANSIT'` atómico (sin `SELECT … FOR UPDATE` + mutar la entidad). Tablas `stock_transfers` y `stock_transfer_items` (estado como `VARCHAR`, sin `CHECK … IN`); movimientos de inventario `TRANSFER_OUT` / `TRANSFER_IN`; auditoría `TRANSFER_CREATED`, `TRANSFER_RECEIVED`, `TRANSFER_CANCELLED`. Los dos negocios se validan contra el negocio del JWT, nunca contra un `businessId` del cliente. *(Preguntas 3 y 6.)*

## Endpoints (propuestos)
- `PATCH /api/v1/backoffice/businesses/{id}/catalog-mode` `{ "catalogMode": "SHARED", "resolutions": [...] }` (`SUPER_ADMIN`). `409` si hay conflictos sin resolver.
- `GET /api/v1/backoffice/businesses/{id}/catalog-mode/preview?to=SHARED` (`SUPER_ADMIN`, solo lectura).
- `GET /api/v1/business/stock?search=&page=` (dueño): stock por producto con una columna por sucursal y el total, agrupado por `catalog_key`. SQL nativo de solo lectura, como las estadísticas.
- `POST /api/v1/business/transfers` `{ fromStoreId, toStoreId, productId, units }` (dueño; solo con traslados).
- `ProductFacade` no cambia su contrato público: la propagación es interna.

## Frontend
- **Back office:** en el detalle del negocio, selector "Catálogo: Independiente / Compartido" (hoy deshabilitado). Al elegir `SHARED` muestra la vista previa con los conflictos antes de confirmar.
- **Productos:** en modo `SHARED`, quien no es dueño ve los campos compartidos de solo lectura con la nota "Catálogo compartido del negocio".
- **Mi negocio (`/business`):** tabla de stock consolidado por producto y sucursal (y traslados, si se aprueban).
- **POS:** no cambia. Cada sucursal vende de su catálogo y su stock.

## Riesgos
1. **Datos existentes** (alto): el paso a `SHARED` empareja y crea productos. Mitigación: vista previa obligatoria, nada automático, todo en una transacción, nada se borra.
2. **Aislamiento por tienda** (alto): las lecturas del stock consolidado cruzan sucursales. Mitigación: las sucursales salen siempre del negocio del usuario autenticado, nunca de la petición, igual que las estadísticas.
3. **Consistencia de las copias:** una escritura que se salte la fachada deja sucursales distintas. Mitigación: prueba que compara las copias tras cada operación y revisión de que nada más escribe `products`.
4. **Concurrencia:** editar el catálogo mientras otra sucursal vende. El stock no se toca al editar, y el `UPDATE` atómico de stock no cambia, así que no hay pérdida de stock; la edición toma las filas en orden de `id` para evitar bloqueos cruzados.
5. **Código de barras repetido** entre sucursales al unirlas (ver RN-SHC-008).
6. **Sin prueba en PostgreSQL:** como `V58` y `V59`, se prueba en H2 y falta una corrida real.

## Plan de implementación (unidades revisables)
| # | Unidad | Riesgo |
|---|---|---|
| F1 | `V60` (`catalog_key`), `PATCH catalog-mode` hacia `SHARED`/`INDEPENDENT`, vista previa y emparejamiento, auditoría | **datos existentes, contrato** |
| F2 | Propagación de altas y ediciones (productos y presentaciones) a todas las sucursales; alta de sucursal nueva | **consistencia, concurrencia** |
| F3 | Stock consolidado del negocio (lectura) y pantalla en `/business` | lectura multi-local |
| F4 | Frontend de back office y bloqueo de edición para no dueños | bajo |
| F5 (opcional) | Traslados entre sucursales | **concurrencia, stock** |

F1, F2 y F5 van cada una en su propio commit y con verificación independiente.

## Pruebas requeridas
- `V60MigrationSqlTest`: filas existentes quedan con `catalog_key NULL`.
- Un negocio `INDEPENDENT` se comporta exactamente como hoy (regresión de productos, ventas y compras).
- Emparejamiento: mismo código de barras → una llave común; sin coincidencia → fila nueva con stock 0; conflictos devueltos y bloqueantes.
- Un producto creado en `SHARED` aparece en todas las sucursales con stock 0; editarlo lo cambia en todas y deja el stock intacto.
- Una venta en la sucursal B no cambia el stock de la A, ni con ventas concurrentes (`StockConcurrencyTest`).
- Aislamiento: el dueño del negocio X no ve productos ni stock del negocio Y; un `SELLER` recibe `403` en `/business/**`.
- `SHARED` → `INDEPENDENT` conserva datos y deja de propagar.
- Traslado (si entra): atómico, no deja stock negativo, rechaza sucursales de otro negocio.

## Preguntas abiertas
1. **Precio por sucursal:** ¿precio común (`SHARED`, propuesta por defecto) o con la opción `PER_BRANCH`? (RN-SHC-011.)
2. **Quién edita el catálogo en modo compartido:** ¿solo el dueño (propuesta) o también el administrador de cada sucursal?
3. **Traslados entre sucursales:** ¿entran en esta fase (F5) o se dejan para después?
4. **Clientes, proveedores y categorías:** esta spec comparte solo productos. ¿Los clientes y proveedores también deben ser comunes al negocio, o siguen por sucursal?
5. **Costo de compra:** se propone por sucursal. ¿Se necesita un costo promedio del negocio en los reportes?
6. **Traslados:** ¿puede un `SUPERVISOR` iniciarlos desde su sucursal, o solo el dueño?
