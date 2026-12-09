<!-- BORRADOR de diseño | 2026-12-09 | pendiente de aprobación; no implementado -->
# Diseño — Fase 2 de `businesses` (catálogo compartido con stock por sucursal)

Parte de `spec.md` (fase 1, `catalog_mode = INDEPENDENT`) y de RN-BIZ-008.

## Objetivo
Un negocio configurado como `SHARED` tiene **un solo catálogo** (mismo producto, código de barras, precio, categoría, impuesto) con **stock separado por sucursal**, vista de stock total y traslados entre sucursales. `INDEPENDENT` queda exactamente como hoy.

## Decisión de modelo (recomendada): enlazar filas, no re-normalizar
Alternativa descartada: partir `products` en `product` (negocio) + `product_stock(product_id, store_id, qty)`. Obliga a tocar ventas, compras, reportes, facturación, `purchaseimports`, `voicesales` y la regla atómica de `adjustStockInStore`.

Elegida: **cada sucursal conserva su fila en `products`** (con su `store_id` y su `quantity_available`) y se añade `products.catalog_group_id BIGINT NULL` (índice). Las filas hermanas de distintas sucursales comparten el mismo `catalog_group_id`.
- Ventas, compras, reportes y `ProductFacade.adjustStock` **no cambian**: siguen operando por tienda con el `UPDATE` condicional atómico.
- `INDEPENDENT`: `catalog_group_id` queda nulo.
- Los datos maestros (nombre, código de barras, código interno, categoría, IVA, UNSPSC, imagen, precio de venta y de compra) se **propagan** a las hermanas en la misma transacción cuando se crea o edita un producto de un negocio `SHARED`. El stock, `min_stock` y `is_active` son por sucursal.
- Precio: parámetro `price_mode` del negocio: `SHARED` (se propaga) o `PER_BRANCH` (cada sucursal conserva el suyo). Pregunta abierta 1.

## Datos (migración `V58`; verificar que siga libre en `main` y `develop`)
- `products.catalog_group_id`.
- `stock_transfers(id, business_id, from_store_id, to_store_id, status, requested_by, received_by, created_at, received_at, note)` y `stock_transfer_items(transfer_id, catalog_group_id, from_product_id, to_product_id, quantity)`. Sin FKs a `stores` eliminables; `status` como `VARCHAR` sin `CHECK … IN` (bug de H2).
- `businesses.price_mode` (`VARCHAR`, sin `CHECK`).
- Auditoría en `business_audit`: `CATALOG_MODE`, `TRANSFER_CREATED`, `TRANSFER_RECEIVED`, `TRANSFER_CANCELLED`.

## Reglas
- **RN-BIZ-009 (Modo)**: lo cambia el `SUPER_ADMIN` (como hoy lo elige al crear). `INDEPENDENT → SHARED` ejecuta un **emparejamiento** por código de barras y, si no hay, por código interno. Los productos que coinciden pasan al mismo `catalog_group_id`. Los que no coinciden se crean con stock 0 en las demás sucursales. Antes de aplicar se devuelve un **informe de conflictos** (mismo código con distinto nombre o precio) y el modo solo cambia con confirmación. `SHARED → INDEPENDENT` solo anula `catalog_group_id`; los productos y el stock no se tocan.
- **RN-BIZ-010 (Alta y edición)**: crear un producto desde cualquier sucursal del negocio lo crea en todas (stock 0 salvo la actual); editar datos maestros los propaga. Una sucursal nueva recibe el catálogo completo con stock 0. Solo el `ADMINISTRATOR` dueño edita datos maestros; `SUPERVISOR` y `SELLER` solo ajustan stock de su sucursal. Se exige que los datos maestros no choquen con `UK_products_store_barcode` / `UK_products_store_internal_code` en ninguna hermana, y si chocan, la operación entera falla.
- **RN-BIZ-011 (Stock total)**: `GET /business/stock?search=` devuelve por `catalog_group_id` el stock por sucursal y el total. Lectura nativa con `JdbcClient`, como `stats`. Las estadísticas consolidadas ganan ranking de productos por grupo.
- **RN-BIZ-012 (Traslados)**: solo entre sucursales del mismo negocio y solo en `SHARED`. Flujo con recepción:
  1. `POST /business/transfers` crea el traslado y descuenta el stock de origen (`adjustStock` condicional; si no alcanza, 409 y no se crea nada).
  2. `POST /business/transfers/{id}/receive` lo marca recibido y suma al destino. Mientras tanto la mercancía queda **en tránsito** (no cuenta en ninguna sucursal, pero sí aparece en el stock total del negocio).
  3. `cancel` antes de recibir devuelve el stock al origen.
  Un traslado **no es venta ni compra**: no genera factura, no pasa por `billing` ni por `sales`. Cada movimiento deja registro en `inventory` (movimientos `TRANSFER_OUT` / `TRANSFER_IN`). El estado y la recepción se resuelven con `UPDATE … WHERE status='IN_TRANSIT'` atómico, sin `SELECT … FOR UPDATE` + mutar la entidad (misma regla de `CLAUDE.md`).
- **RN-BIZ-013 (Aislamiento)**: se mantiene RN-BIZ-001. El negocio sale siempre del JWT; los endpoints de traslados validan que ambas sucursales pertenezcan al negocio del dueño y nunca aceptan un `businessId` del cliente. Las escrituras multi-sucursal ocurren solo en estas operaciones puntuales (propagación y traslados), no en el resto de la API, que sigue operando sobre un solo `store_id`.
- **RN-BIZ-014 (Qué sigue separado)**: clientes, proveedores, compras, caja y plan siguen por local. Compartir clientes o proveedores es otra fase.

## Impacto en otros módulos
- `products`: propagación en el servicio al crear o editar, con un `Facade` nuevo para que `businesses` lo invoque (nunca el repositorio).
- `purchaseimports`: crear el producto desde la factura de un proveedor en modo `SHARED` pasa por el mismo camino de propagación.
- `inventory`: nuevos tipos de movimiento.
- Frontend: la sección `/business` añade las pestañas "Stock total" y "Traslados"; `/products` indica que el catálogo es compartido y bloquea los campos maestros a quien no es dueño.

## Fases de entrega
| Paso | Contenido | Riesgo |
|---|---|---|
| P1 | `V58`, `catalog_group_id`, emparejamiento y informe de conflictos (solo lectura) | datos |
| P2 | Propagación de alta y edición | consistencia |
| P3 | Stock total (lectura) | bajo |
| P4 | Traslados con recepción | **concurrencia / stock** |
| P5 | Frontend | bajo |

## Pruebas
Dos traslados simultáneos que superan el stock de origen (solo uno gana); recepción doble (idempotente); cancelar tras recibir (409); propagación con choque de código de barras (revierte todo); `INDEPENDENT` sin cambios (regresión); aislamiento: un dueño no mueve stock de otro negocio.

## Preguntas abiertas
1. ¿Precio compartido para todo el negocio o editable por sucursal (`price_mode`)? Recomendado: `SHARED` por defecto, con `PER_BRANCH` como opción.
2. ¿Traslado con recepción confirmada (recomendado) o instantáneo?
3. ¿Puede el `SUPERVISOR` iniciar traslados desde su sucursal?
4. ¿Cambiar el modo lo hace solo `SUPER_ADMIN` (recomendado) o también el dueño?
