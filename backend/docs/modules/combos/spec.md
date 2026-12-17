<!-- spec-version: 1.1 | last-updated: 2026-12-12 -->
# Módulo: Combos

Un combo es un **paquete de precio fijo** armado por el administrador con productos del local (su unidad suelta o una de sus presentaciones), cada uno con su cantidad. Ejemplo: "Combo Desayuno" = 2 cafés + 1 paquete x6 de galletas, por $8.000.

> **Estado:** implementado: combos (`V70`), su venta y devolución como una sola línea (`V71`), la página **Combos** del administrador y su venta en el POS.

## Dependencias
- **Requiere**: `products` (`ProductFacade`: producto, su IVA, su precio y sus presentaciones activas).
- **Requerido por**: `sales` (vende combos vía `ComboFacade`), frontend (página Combos y POS).

## Decisión de diseño
- El combo **no tiene stock propio**: lo que se puede vender lo limitan las existencias de sus componentes. El stock sigue siendo el de cada producto, en unidades sueltas (ver `modules/products/presentations.md`).
- Se vende como **una sola línea** de venta y de factura electrónica, con el precio y el IVA del combo (decisión del dueño del producto: el tiquete y la factura dicen "Combo Desayuno"). Por eso el combo tiene **IVA propio** en vez de heredar el de cada producto.
- Los componentes se guardan por referencia (`product_id`, `presentation_id`); nombre y precio de lista se leen del catálogo al mostrar el combo. La venta copia lo facturado en la línea, así que editar el combo no cambia ventas ya hechas.

## Reglas de Negocio

### RN-COMBO-001 — Componentes
- Un combo tiene entre **1 y 20** componentes. Cada uno es un producto **activo** del local, opcionalmente una de sus presentaciones **activas**, con cantidad entre **1 y 1.000**.
- No se repite el mismo producto con la misma presentación: se ajusta la cantidad en una sola línea. El mismo producto sí puede ir como unidad y como paquete.
- Un combo lleva `quantity × unidades por presentación` unidades sueltas de cada componente (1 para la unidad base).

### RN-COMBO-002 — Precio
- `sale_price` lo fija el administrador, con IVA incluido, y debe ser **mayor que cero**. No se compara contra el costo ni contra la suma de los precios de lista.
- `regularPrice` (respuesta) es lo que costarían hoy los componentes comprados por separado; solo es referencia para la pantalla.

### RN-COMBO-003 — IVA Propio
- `tax_rate` es **0, 5 o 19**. Si se omite al guardar, toma la **tarifa más alta** de sus productos. El administrador puede elegir otra; la línea de venta y la factura llevan solo esta tarifa, aunque los productos tengan tarifas distintas.

### RN-COMBO-004 — Activo y Vendible
- Desactivar un combo no borra nada ni altera ventas hechas. Los productos o presentaciones de un combo pueden desactivarse después: el combo sigue existiendo, pero `sellable = false` y el POS no lo ofrece hasta corregirlo o reactivarlos.
- Al editar, los componentes se reemplazan completos y deben cumplir RN-COMBO-001 de nuevo.

### RN-COMBO-005 — Venta
- Una línea `item_type = COMBO` con `combo_id`, nombre del combo, cantidad en combos, precio e IVA del combo. Los precios salen del servidor; el POS solo manda `comboId` y cantidad.
- Cada componente descuenta `cantidad × unidades por combo` con el mismo `UPDATE` atómico de `adjustStock` y un movimiento `VENTA`. Si alguno no alcanza, se rechaza toda la venta (mismo mensaje de stock insuficiente).
- Se vende solo si el combo es vendible (RN-COMBO-004). La línea no lleva `presentationId` (400 si llega).
- La línea guarda en `sale_item_components` las unidades que movió cada producto. En la factura electrónica es una sola línea: nombre del combo, cantidad en combos, IVA del combo, unidad `94` y UNSPSC genérico `999` (no tiene uno propio).
- La idempotencia de la venta (`sameTicket`) distingue combos: reenviar la misma clave con otro combo es otra venta (409).

### RN-COMBO-006 — Devolución
- Se devuelven **combos completos**: lo devolvible se mide en la cantidad de la línea, y cada combo devuelto repone las unidades de todos sus componentes según la copia guardada al vender (editar el combo después no cambia lo que se repone).

### RN-COMBO-007 — Reportes
- Las unidades vendidas por producto (más vendidos) y la rentabilidad incluyen las que salieron dentro de combos. La rentabilidad usa la misma fórmula que las líneas sueltas, `(precio de lista − costo) × unidades`: no refleja el precio rebajado del combo (igual que hoy no refleja el descuento del tiquete).

**Productos por peso**: no van en un combo ("El producto X se vende por peso y no puede ir en un combo"), y un producto que está en un combo, activo o no, no puede pasar a venderse por peso ("El producto X está en un combo: quítalo del combo antes de venderlo por peso", vía `products.WeightChangeValidator`): el combo tiene precio fijo y una pesada no (`../products/weighed-products.md`, RN-PESO-010).

## Requerimientos Funcionales

### RF-COMBO-001 — Gestionar Combos (`ADMINISTRATOR`)
- Crear, editar, activar/desactivar, ver y listar los combos del local (activos e inactivos).

### RF-COMBO-002 — Combos en la Pantalla de Ventas (`ADMINISTRATOR`, `SUPERVISOR`, `SELLER`)
- Listar los combos vendibles del local.

## API Endpoints

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/v1/combos` | ADMINISTRATOR | Todos los combos del local, por nombre |
| GET | `/api/v1/combos/pos` | ADMINISTRATOR, SUPERVISOR, SELLER | Combos vendibles (RN-COMBO-004) |
| GET | `/api/v1/combos/{id}` | ADMINISTRATOR | Un combo |
| POST | `/api/v1/combos` | ADMINISTRATOR | Crea (`SaveComboCommand`) |
| PUT | `/api/v1/combos/{id}` | ADMINISTRATOR | Reemplaza nombre, precio, IVA y componentes |
| PATCH | `/api/v1/combos/{id}/status` | ADMINISTRATOR | `{ "active": true|false }` |

`SaveComboCommand`: `{ name, salePrice, taxRate?, components: [{ productId, presentationId?, quantity }] }`.
`ComboDto`: `{ id, name, salePrice, taxRate, active, components: [{ productId, productName, presentationId, presentationName, quantity, unitsPerPresentation, unitPrice, active }], regularPrice, sellable }`.

## Modelo de Datos (`V70`)
- `combos`: `id`, `store_id` (FK `stores`), `name` (100), `sale_price` DECIMAL(12,2), `tax_rate` DECIMAL(5,2), `active`, `created_at`, `updated_at`. Índice `(store_id)`.
- `combo_items`: `id`, `combo_id` (FK), `product_id` (FK `products`), `presentation_id` (FK `product_presentations`, NULL = unidad), `quantity`. Índice `(combo_id)`.
- Sin `CHECK … IN` (bug de H2); las reglas se validan en Java. El borrado de un local (`StorePurgeDao`) elimina combos y componentes antes que los productos.

## Permisos
- Gestión: solo `ADMINISTRATOR` (`@PreAuthorize("hasRole('ADMINISTRATOR')")`). Lectura para el POS: los tres roles de un local.
- Todo se filtra por `TenantContext.getStoreId()`; un combo de otro local responde 404.

## Frontend
- **Combos** (`/combos`, solo `ADMINISTRATOR`, enlace en el menú lateral): lista con valor del combo, valor sugerido, IVA y estado (`Activo`, `Inactivo` o `No disponible` cuando algún producto o paquete está inactivo). El formulario va en este orden: nombre, productos y valores. Busca en el catálogo activo del POS productos y paquetes y suma la cantidad si se agrega el mismo dos veces. Con al menos un producto muestra el **valor sugerido** (la suma de sus productos y paquetes a su precio de hoy por su cantidad, en pesos enteros) y la casilla **valor del combo**, que es el precio que se cobra: arranca vacía en un combo nuevo, el administrador la escribe o la llena con el botón "Usar valor sugerido", y al editar muestra el valor guardado. También muestra el ahorro frente al sugerido y ofrece IVA `Automático` (el más alto de sus productos), 0, 5 o 19 %. Las reglas se reflejan en `utils/combos.js` para avisar antes de guardar; el servidor las valida igual.
- **POS**: los combos vendibles salen en la grilla con su propio chip "Combos" y la etiqueta "Combo"; la tarjeta muestra cuántos se pueden armar con el stock de sus productos y queda "Agotado" en 0. El stock de un producto lo comparten sus unidades sueltas, sus paquetes y los combos del ticket (`utils/stockCheck.js`). La venta manda solo `comboId` y cantidad (`toSaleLine`, `createSaleApi`).
- Ventas y devoluciones muestran la etiqueta "Combo" en la línea.

## Fuera de alcance (por ahora)
- Código de barras propio del combo; venta de combos por el asistente de voz (el POS no le manda las líneas de combo y las conserva en el ticket tras cada turno); componentes que sean servicios; combos con opciones a elegir ("bebida a elección").
