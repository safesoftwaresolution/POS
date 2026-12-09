<!-- spec-version: 0.1 (propuesta, sin implementar) | last-updated: 2026-12-09 -->
# Caja — Incluir en el turno las ventas del día hechas sin turno abierto

> **Estado: propuesta para aprobar. No hay código.** Complementa `spec.md` (RN-CAJ-002 y RN-CAJ-009). Parte de un borrador de otra sesión (rama `claude/branch-statistics-access-sa9zs6`), corregido contra el código: no existe el estado "anulada" en `sales`, y el backend no maneja zona horaria.

## Problema
Con `cash_register_settings.required = false`, un usuario puede vender sin turno abierto: la venta queda con `cash_session_id = NULL`. Si abre caja después, esas ventas no cuentan en su efectivo esperado ni en su arqueo. También es el destino de las ventas sin conexión cuyo turno ya se cerró (`../sales/offline-sales.md`, RN-OFF-008).

## Propuesta
Al abrir un turno, el sistema detecta las ventas de **hoy** sin turno de ese usuario y pregunta si se pasan a esa caja.

### Qué es una venta "huérfana"
- Mismo local (`TenantContext`) y mismo usuario que abre el turno.
- `cash_session_id IS NULL`.
- Creada **hoy**, en la zona horaria del local, hasta ahora.
- Lo mismo aplica a abonos de fiado en efectivo (`credit_movements`) y devoluciones con `cash_refund > 0` (`sale_returns`) sin turno.
- No hay criterio de "anulada": una venta no se anula, se corrige con una devolución (que ya es su propio registro).

### Zona horaria (decisión nueva)
El backend hoy usa la zona del servidor y ningún módulo define la del local. Para que "hoy" no dependa de dónde corre el servidor se añade `cash-register.zone` (por defecto `America/Bogota`) y se usa solo para esta ventana. No cambia cómo se guardan ni se muestran las fechas en el resto del sistema.

### Flujo
1. `POST /cash-sessions/open` no cambia. Su respuesta añade `orphanSales: { count, cashTotal, totalByPaymentMethod }`, calculado con una lectura nativa en `CashRegisterReadDao`.
2. Si `count > 0`, el POS muestra: "Hay N ventas de hoy sin caja ($X en efectivo). ¿Incluirlas en esta caja?", con la lista y casillas para excluir alguna.
3. Si confirma: `POST /cash-sessions/{id}/adopt-sales` con `{ "saleIds": [...] }` o `{ "all": true }`. Si no confirma, quedan como están y se puede hacer después, mientras el turno siga abierto, desde `/cash`.

## Reglas
- **RN-CAJ-010 (Quién):** solo el dueño del turno `OPEN` adopta sus propias ventas. Que el `ADMINISTRATOR` adopte ventas de otros queda como pregunta 2.
- **RN-CAJ-011 (Idempotencia y carrera):** `UPDATE sales SET cash_session_id = :id, cash_session_late = TRUE WHERE id IN (…) AND cash_session_id IS NULL AND store_id = :store AND user_id = :user`. Lo ya adoptado o ajeno se ignora y se informa. Antes se toma el mismo bloqueo que una venta (`UPDATE cash_sessions SET last_activity_at = now WHERE id = :id AND status = 'OPEN'`, RN-CAJ-008): un cierre simultáneo espera, o la adopción falla con 409 `CashSessionClosed`.
- **RN-CAJ-012 (Cierre inmutable):** nunca se adopta en un turno `CLOSED`, ni se mueve una venta que ya tiene turno (RN-CAJ-002).
- **RN-CAJ-013 (Efectivo esperado):** lo adoptado suma con la fórmula de RN-CAJ-003. El fondo inicial sigue siendo el efectivo que había al abrir; el arqueo cuadra si el cajón contiene también el efectivo vendido antes.
- **RN-CAJ-014 (Trazabilidad):** columna `cash_session_late BOOLEAN NOT NULL DEFAULT FALSE` en `sales`, `credit_movements` y `sale_returns`, y un registro `audit` `CASH_SESSION_ADOPT` (turno, cantidad, monto en efectivo, quién). El detalle del turno las marca como "incluidas después".
- No toca facturación: la venta y su factura DIAN no cambian, solo el vínculo con el turno.
- Con `required = true` no hay ventas huérfanas nuevas; la función sirve para las del día anteriores a activarlo y para las ventas sin conexión tardías.

## Migración
Solo `ALTER TABLE … ADD COLUMN cash_session_late BOOLEAN NOT NULL DEFAULT FALSE` en tres tablas (seguro en H2, sin `CHECK`). Usa la siguiente versión libre **al implementar** (hoy `V60`, que también quiere el catálogo compartido: se asigna por orden de entrega).

## Pruebas requeridas
- Adoptar suma al `expectedCash` solo la parte en efectivo y deja el resto por método.
- Adoptar dos veces la misma venta no la cuenta dos veces.
- No se adopta una venta ajena, de otro local ni de otro día.
- Un cierre simultáneo no pierde ni duplica lo adoptado (patrón de `CashRegisterSalesIntegrationTest`).
- La ventana "hoy" respeta `cash-register.zone`, incluso cerca de la medianoche.

## Preguntas abiertas
1. ~~Ventana~~ Resuelta: **día calendario** (desde las 00:00 en `cash-register.zone` hasta ahora). No hay ventana de N horas.
2. ¿Puede el administrador adoptar ventas de otros vendedores?
3. ¿Preguntar siempre al abrir y también permitirlo después desde `/cash`? (Recomendado: ambos.)
4. ¿Adoptar es opcional, o con ventas huérfanas debe resolverse antes de cerrar el turno?
