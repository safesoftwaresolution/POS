<!-- spec-version: 1.0.1 | last-updated: 2026-12-12 -->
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

## Fuera de alcance (por ahora)
- Promociones en porcentaje, por producto, con fechas de vigencia o con tope de usos.
