<!-- spec-version: 1.1.0 | last-updated: 2026-12-20 -->
# Módulo: Promociones

Una promoción es un **monto fijo en pesos** que se descuenta del total de un tiquete. El administrador las crea desde la pestaña **Promociones** de la página de Productos y las enciende o apaga para todo el local con un interruptor. Ejemplo: "Cliente frecuente" = $2.000 menos.

> **Estado:** implementado: promociones e interruptor (`V74`) y su aplicación en la venta.

## Dependencias
- **Requiere**: `settings` (`SettingsFacade.promotionsEnabled` / `setPromotionsEnabled`: el interruptor vive en `settings.promotions_enabled`).
- **Requerido por**: `sales` (`amountForSale` al registrar una venta con `promotionId`), frontend (pestaña Promociones de Productos y POS).

## Decisión de diseño
- Solo **monto fijo** sobre el tiquete completo (decisión del dueño del producto). No hay porcentajes ni precios especiales por producto.
- El interruptor es una preferencia del local, como las demás del POS, por eso vive en `settings` y no en la tabla de promociones.
- Las ventas no apuntan a una promoción: borrar una no afecta ventas hechas.

## Reglas de Negocio

### RN-PROMO-001 — Datos
- `name`: obligatorio, se recorta, máximo **60** caracteres, **único en el local** sin distinguir mayúsculas (otro local puede usar el mismo nombre).
- `amount`: mayor que cero, máximo **2 decimales**, hasta 1.000.000.000.

### RN-PROMO-002 — Interruptor
- Arranca **apagado** en todo local (incluidos los existentes al aplicar `V74`).
- Apagado: el POS no recibe promociones (`/pos` devuelve la lista vacía) y el servidor no deja aplicar ninguna (`amountForSale` → 400 "Las promociones están apagadas en este local"). Las promociones guardadas se conservan.

### RN-PROMO-003 — Venta
- Una venta aplica **una** promoción por `promotionId`; el servidor toma su valor y lo suma al descuento manual (detalle en `modules/sales/spec.md`, "Promoción"). El tope de descuento del vendedor aplica solo a la parte manual.
- El descuento total (manual + promoción) debe quedar por debajo del total del tiquete.

## Requerimientos Funcionales

### RF-PROMO-001 — Gestionar Promociones (`ADMINISTRATOR`)
- Crear, editar, eliminar y listar las promociones del local; encender o apagar el interruptor.

### RF-PROMO-002 — Promociones en la Pantalla de Ventas (`ADMINISTRATOR`, `SUPERVISOR`, `SELLER`)
- Leer el interruptor y las promociones que el POS puede ofrecer.

## API Endpoints

| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/v1/promotions` | ADMINISTRATOR | Interruptor y todas las promociones, por nombre |
| GET | `/api/v1/promotions/pos` | ADMINISTRATOR, SUPERVISOR, SELLER | Interruptor y promociones; lista vacía si está apagado |
| POST | `/api/v1/promotions` | ADMINISTRATOR | Crea (`SavePromotionCommand`) → 201 |
| PUT | `/api/v1/promotions/{id}` | ADMINISTRATOR | Cambia nombre y valor |
| DELETE | `/api/v1/promotions/{id}` | ADMINISTRATOR | Elimina → 204 |
| PATCH | `/api/v1/promotions/enabled` | ADMINISTRATOR | `{ "enabled": true|false }` → 204 |

`SavePromotionCommand`: `{ name, amount }`. `PromotionDto`: `{ id, name, amount }`. `PromotionCatalogDto`: `{ enabled, promotions: [PromotionDto] }`.

## Modelo de Datos (`V74`)
- `promotions`: `id`, `store_id` (FK `stores`), `name` (60), `amount` DECIMAL(12,2), `created_at`, `updated_at`. `UK_promotions_store_name (store_id, name)` respalda la unicidad (la validación sin mayúsculas está en Java).
- `settings.promotions_enabled` BOOLEAN NOT NULL DEFAULT FALSE.
- El borrado de un local (`StorePurgeDao`) elimina sus promociones.

## Permisos
- Gestión e interruptor: solo `ADMINISTRATOR`. Lectura para el POS: los tres roles de un local.
- Todo se filtra por `TenantContext.getStoreId()`; una promoción de otro local responde 404.

## Promociones de producto (V81)

Un **precio fijo** ligado a un producto o a **una** de sus presentaciones (sin presentación = la unidad suelta), con la fecha en que arranca y cuántos días dura. Conviven con las promociones de tiquete y usan el mismo interruptor del local.

### RN-PROMO-010 — Datos
- `name` (único en el local sin distinguir mayúsculas, máximo 60), `productId` (activo, no por peso), `presentationId` opcional (activa, del mismo producto), `promoPrice` mayor que cero con máximo 2 decimales, `startsOn` y `durationDays` (1 a 366). `ends_on = startsOn + durationDays - 1`: el primer y el último día cuentan.
- `requiredQuantity` (`V85`, 1 a 1000, por defecto 1): unidades iguales (mismo producto y presentación) que forman el grupo. Desde 2, `promoPrice` es el precio del **grupo completo** y debe dividirse exacto entre las unidades, para que precio unitario × cantidad cuadre en la factura.
- Vigente hoy = `starts_on <= hoy <= ends_on` (fecha del servidor).

### RN-PROMO-011 — Venta
- La línea manda `productPromotionId`; `priceForSale` exige interruptor encendido, promoción del local (404 si no), vigente (400) y ligada a **ese** producto y **esa** presentación (400). El precio sale de la promoción; la línea guarda promoción, nombre y precio normal (`V81`, sin FK). Detalle en `modules/sales/spec.md`.
- Con `requiredQuantity` ≥ 2 la cantidad de la línea con promoción debe ser múltiplo (400 si no); las unidades sobrantes van en otra línea a precio normal. El precio unitario de la línea es `promoPrice / requiredQuantity`. La línea guarda `promotion_quantity`, y una corrección de venta solo puede moverla por grupos completos.
- El POS ofrece por línea un check "Precio normal" / una opción por promoción vigente; por defecto va el precio normal. Una promoción por cantidad solo aparece al llegar la línea a esa cantidad; marcada, cobra los grupos completos y el resto a precio normal (3 unidades = 1 par + 1). Si la cantidad baja del grupo, no aplica. Una promoción que termina o se borra con el ticket abierto vuelve la línea al precio normal.

### RN-PROMO-012 — Auditoría y constancia
- Crear, editar y eliminar quedan en la bitácora (`entityType = PRODUCT_PROMOTION`, `GET /api/v1/audit?entityType=PRODUCT_PROMOTION&entityId=`) con usuario y campos antes/después.
- El tiquete imprime bajo la línea `Promo: <nombre> (normal $X)`; el nombre de la línea (y por tanto la factura) lleva `(<nombre>)`.

### API
| Método | Ruta | Rol | Descripción |
|---|---|---|---|
| GET | `/api/v1/promotions/products` | ADMINISTRATOR | Todas, vigentes o no |
| GET | `/api/v1/promotions/products/pos` | ADMINISTRATOR, SUPERVISOR, SELLER | Solo las vigentes hoy; vacío si el interruptor está apagado |
| POST | `/api/v1/promotions/products` | ADMINISTRATOR | Crea (`SaveProductPromotionCommand`) → 201 |
| PUT | `/api/v1/promotions/products/{id}` | ADMINISTRATOR | Edita |
| DELETE | `/api/v1/promotions/products/{id}` | ADMINISTRATOR | Elimina → 204 (las ventas hechas conservan su copia) |

`SaveProductPromotionCommand`: `{ name, productId, presentationId?, promoPrice, startsOn, durationDays, requiredQuantity? }`. `ProductPromotionDto`: `{ id, name, productId, productName, presentationId, presentationName, promoPrice, startsOn, endsOn, durationDays, validToday, requiredQuantity }`.

### Modelo de datos (`V81`)
`product_promotions` y las columnas `sale_items.product_promotion_id`, `promotion_name`, `regular_unit_price`; `V85` añade `product_promotions.required_quantity` y `sale_items.promotion_quantity`. `StorePurgeDao` la borra al eliminar un local y al vaciar el catálogo.

## Fuera de alcance (por ahora)
- Promociones en porcentaje o con tope de usos; elegir precios distintos del mismo producto dentro de una misma línea del ticket; el asistente de voz vende siempre al precio normal.

## Bonos (V83, V84)

Un **bono** es una promoción del local con **compra mínima** (`minPurchase`, mayor que su valor). Opcionalmente tiene último día (`validUntil`, inclusive) y días en que no se recibe (`blockedDates`, máximo 30). Se crea en la misma pestaña de Promociones y, como toda promoción, solo existe en la sede que lo creó.

- El POS avisa en el ticket, antes de cobrar, si aplica bono o por qué no. El cajero lo marca solo si el cliente lo entrega.
- El servidor valida compra mínima (sobre el total sin descuento), vigencia y días bloqueados (hora de `America/Bogota`).
- Uno por venta; no se suma a descuento manual ni a promociones de producto. Los combos son productos de precio fijo y sí lo admiten.
- La venta guarda `voucher_name` y `voucher_min_purchase`; el tiquete imprime ""VENTA CON BONO APLICADO"".
- Una corrección de líneas no puede dejar la venta por debajo de la compra mínima.
- Los bonos físicos no tienen código: el sistema no detecta la reutilización; hay que recoger el bono.

Desde V84 un bono también puede tener `validFrom` (primer día en que se recibe, inclusive). Requiere compra mínima y no puede ser posterior a `validUntil`. Ambas fechas se configuran en Productos → Promociones.
