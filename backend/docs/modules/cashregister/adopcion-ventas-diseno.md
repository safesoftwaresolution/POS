<!-- BORRADOR de diseño | 2026-12-09 | pendiente de aprobación; no implementado -->
# Diseño — Incluir en la caja las ventas del día hechas sin turno abierto

Complementa `spec.md` (RN-CAJ-002 y RN-CAJ-009).

## Problema
Con `cash_register_settings.required = false`, un usuario puede vender sin turno abierto: la venta queda con `cash_session_id = NULL`. Si abre caja después, esas ventas no cuentan en su efectivo esperado ni en su arqueo.

## Propuesta
Al abrir un turno, el sistema detecta las ventas de **hoy** sin turno y pregunta si se pasan a esa caja.

### Qué se considera "huérfano"
Una venta que cumple todo lo siguiente:
- mismo local (`TenantContext`) y mismo usuario que abre;
- `cash_session_id IS NULL`;
- registrada desde las 00:00 de hoy en la zona horaria del local (Colombia) hasta ahora (ventana configurable: `cash-register.adopt-window-hours`, por defecto el día en curso);
- estado completada (las anuladas no cuentan);
- el abono de fiado en efectivo (`credit_movements`) y la devolución en efectivo (`sale_returns`) sin turno, del mismo usuario y día, se tratan igual.

### Flujo
1. `POST /cash-sessions/open` no cambia. Su respuesta añade `orphanSales: { count, cashTotal, totalByPaymentMethod }`, que se calcula con una lectura nativa (`CashRegisterReadDao`).
2. El frontend, si `count > 0`, muestra un modal: "Hay N ventas de hoy sin caja ($X en efectivo). ¿Incluirlas en esta caja?", con la lista y casillas para excluir alguna.
3. Si confirma: `POST /cash-sessions/{id}/adopt-sales` con `{ "saleIds": [...] }` o `{ "all": true }`. Si no confirma, quedan como están y se puede hacer más tarde mientras el turno siga abierto y dentro de la ventana.

### Reglas
- **RN-CAJ-010**: adoptar solo en un turno `OPEN` del propio usuario. El `ADMINISTRATOR` puede hacerlo en nombre de un turno ajeno que él mismo cierre por fuerza (opcional, pregunta 2).
- **RN-CAJ-011 (Idempotencia y carrera)**: `UPDATE sales SET cash_session_id = :id, cash_session_late = TRUE WHERE id IN (…) AND cash_session_id IS NULL AND store_id = :store AND user_id = :user`. Las filas ya adoptadas o ajenas se ignoran y se informan. Antes se hace `UPDATE cash_sessions SET last_activity_at = now WHERE id = :id AND status = 'OPEN'`, el mismo bloqueo que usa una venta (RN-CAJ-008), de modo que un cierre simultáneo o espera o falla con 409 `CashSessionClosed`.
- **RN-CAJ-012 (Cierre inmutable)**: nunca se adopta en un turno `CLOSED`, ni se mueve una venta que ya tiene turno (RN-CAJ-002).
- **RN-CAJ-013 (Efectivo esperado)**: las ventas adoptadas suman al `expectedCash` con la fórmula de RN-CAJ-003. El fondo inicial sigue siendo el efectivo que había al abrir, por lo que el arqueo cuadra solo si el cajón contiene también ese efectivo vendido antes.
- **RN-CAJ-014 (Trazabilidad)**: columna `cash_session_late BOOLEAN NOT NULL DEFAULT FALSE` en `sales`, `credit_movements` y `sale_returns`, más un registro en `audit` (`CASH_SESSION_ADOPT`: turno, cantidad, monto en efectivo, quién). El detalle del turno marca estas ventas como "incluidas después".
- No toca facturación: la venta y su factura DIAN no cambian, solo el vínculo contable con el turno.
- Cuando el local exige caja (`required = true`) no hay ventas huérfanas nuevas; la función sigue sirviendo para las anteriores a la activación del mismo día.

### Migración `V58` (o la siguiente libre)
Solo `ALTER TABLE … ADD COLUMN cash_session_late BOOLEAN NOT NULL DEFAULT FALSE` (seguro en H2, sin `CHECK`). Es independiente de la `V58` de `businesses` fase 2: acordar el orden al implementar.

## Preguntas abiertas
1. ¿Ventana del día calendario o de las últimas N horas?
2. ¿Puede el administrador adoptar ventas de otros vendedores en su turno?
3. ¿Preguntar siempre al abrir o permitirlo también después, desde `/cash`? Recomendado: ambos.
4. ¿Adoptar es opcional o, si hay ventas huérfanas, debe resolverse antes de cerrar el turno?
