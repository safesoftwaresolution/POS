<!-- spec-version: 1.3 | last-updated: 2026-10-30 -->
# Módulo: Reportes (Reports)

## Dependencias
- **Requiere (read-only)**: sales, purchases, inventory, products
- **Requerido por**: ninguno

## Reglas de Negocio
Este módulo no define reglas de negocio propias. Solo consulta datos de otros módulos.

- **Sin dependencia de código**: lee las tablas por SQL (`JdbcClient`, parámetros nombrados) y no importa las Facades de los otros módulos; es la excepción CQRS declarada en `_architecture.md`. Su interfaz pública se llama `ReportService` (no `ReportFacade`).
- **Alcance por local**: todas las consultas filtran por el `storeId` de la sesión.
- **Período por defecto**: si no se envían `dateFrom`/`dateTo` se usan los **últimos 30 días** (no \

**Productos por peso** (`../products/weighed-products.md`): venden gramos con precios por kilo. La rentabilidad divide su margen por 1000 y en más vendidos `quantitySold` son gramos, con `soldByWeight = true`, y el orden usa kilos.

## Requerimientos Funcionales

### RF-REP-001 — Reporte de Ventas por Período
- **Prioridad**: Alta
- Rango de fechas, total vendido, cantidad de transacciones, desglose por vendedor.

### RF-REP-002 — Reporte de Productos Más Vendidos
- **Prioridad**: Media
- Top N productos por cantidad vendida en un período.

### RF-REP-003 — Reporte de Inventario Actual (Stock)
- **Prioridad**: Alta
- Listado de productos con stock actual, stock mínimo, estado de alerta.
- Productos con stock ≤ minStock se marcan como "Bajo Stock".

### RF-REP-004 — Reporte de Rentabilidad
- **Prioridad**: Media
- Margen de utilidad por producto: `(salePrice - purchasePrice) × cantidadVendida`.

### RF-REP-005 — Reporte de Compras por Período
- **Prioridad**: Media
- Total invertido en compras, desglose por proveedor.

## API Endpoints

### GET /api/v1/reports/sales
- **Permisos**: Admin
- **Query params**: dateFrom, dateTo

### RF-REP-008 — Mapa de Calor de Ventas
- **Prioridad**: Media
- Ventas agrupadas por **día de la semana ISO** (1 = lunes … 7 = domingo) y **hora** (0-23) del `created_at`, con la cantidad de ventas y el monto de cada franja. Solo devuelve las franjas con ventas (el cliente rellena las vacías) y está ordenado por día y hora. Alcance: el local de la sesión.
- Sin fechas usa los últimos 30 días. El SQL usa `EXTRACT(ISODOW …)` y `EXTRACT(HOUR …)`, válidos en H2 y PostgreSQL; el alias de la hora es `hourOfDay` porque `hour` es palabra reservada en H2. `SalesHeatmapReportTest` ejecuta la consulta real contra el esquema Flyway.

### GET /api/v1/reports/sales-heatmap
- **Permisos**: Admin (son datos de dinero, como `/reports/sales`)
- **Query params**: dateFrom, dateTo
- **Respuesta**: `[{ dayOfWeek, hourOfDay, transactionCount, totalSold }]`

### RF-REP-010 — Consolidado Diario de Ventas
- **Prioridad**: Media
- Totales de un rango de fechas: número de ventas, vendido, devoluciones y neto, vendido por método de pago y una fila por día con movimiento. Las ventas anuladas no cuentan. Una devolución resta **el día en que se hace**, no el de la venta.
- Los abonos de fiado no se suman: la venta a fiado ya cuenta el día en que se hizo.
- UI: Ventas (solo Administrator): total del período, gráfica y tabla por día según el filtro de fechas (con atajo "Ayer") y botón "Imprimir consolidado" (80 mm: una línea por día y totales, sin listar las ventas). `DailySalesReportTest` ejecuta las consultas reales contra el esquema Flyway.

### GET /api/v1/reports/daily-sales
- **Permisos**: Admin
- **Query params**: dateFrom, dateTo (`yyyy-MM-dd`, obligatorios e incluidos; máximo 366 días, si no 400)
- **Respuesta**: `{ dateFrom, dateTo, salesCount, totalSold, totalReturned, netTotal, totalByPaymentMethod, days: [{ date, salesCount, totalSold, totalReturned, netTotal }] }`

### GET /api/v1/reports/top-products
- **Permisos**: Admin
- **Query params**: dateFrom, dateTo, limit (default 10)

### RF-REP-009 — Total Generado por Producto Seguido
- **Prioridad**: Media
- Para cada producto que el Administrator marcó en Productos (`products.track_revenue`, RF-PROD-007): lo vendido en el período como línea de producto (`sale_items.item_type = 'PRODUCT'`, `subtotal` ya con descuento; los packs cuentan con su precio), menos las devoluciones de esas líneas (`sale_return_items`). Las ventas anuladas (`voided_at`) no cuentan. Lo vendido dentro de combos **no** se incluye: el precio del combo no se reparte por producto.
- El período filtra por la fecha de la venta; la devolución resta aunque se haya hecho después. `quantitySold` son unidades sueltas vendidas menos devueltas (gramos si se vende por peso). `salesCount` son ventas distintas.
- Un producto marcado sin ventas sale en 0. Orden: total generado de mayor a menor, luego nombre. Sin fechas: los últimos 30 días.
- UI: Ventas → pestaña "Por producto" (solo Administrator), con atajos Hoy / 7 días / Este mes y botón "Imprimir tirilla" (80 mm: por producto vendido, devoluciones, generado, cantidad, % del total y promedio por venta; totales y el que más generó). Cada fila tiene además su propia tirilla de un solo producto: cantidad, ventas, vendido, devoluciones, generado, promedio por venta y precio promedio por unidad (por kilo si se vende por peso). `TrackedProductsRevenueReportTest` ejecuta la consulta real contra el esquema Flyway.
- Vendedor: Mis ventas → botón "Imprimir tirilla", que abre la lista de los productos marcados (solo nombres, sin cifras en pantalla) para imprimir la tirilla general ("Imprimir todos") o la de un solo producto, **siempre del día de hoy**; no elige fechas ni cambia qué productos se siguen. Aplica a todos los vendedores e incluye las ventas de todo el local de los productos marcados, no solo las propias. Si no hay productos marcados, avisa y no imprime.

### GET /api/v1/reports/tracked-products
- **Permisos**: Admin
- **Query params**: dateFrom, dateTo
- **Respuesta**: `[{ productId, productName, soldByWeight, quantitySold, salesCount, grossAmount, returnedAmount, netAmount }]`

### GET /api/v1/reports/tracked-products/today
- **Permisos**: Seller
- **Query params**: ninguno. El día lo fija el servidor (zona del JVM); cualquier parámetro se ignora.
- **Respuesta**: igual que `/tracked-products`.

### GET /api/v1/reports/stock
- **Permisos**: Admin, Supervisor
- **Query params**: belowMinStock (boolean)

### RF-REP-007 — Lotes Vencidos y Próximos a Vencer
- **Prioridad**: Media
- Una fila **por lote** (`product_lots`, ver `products/spec.md` RN-PROD-004/005) de productos **activos** que todavía **tiene unidades** y cuyo vencimiento ya pasó o cae dentro de la ventana, del que vence primero al último (empate: nombre y luego lote). Lotes agotados, productos inactivos o sin lotes no aparecen; el alcance es el local de la sesión.
- `lotRemaining` es lo que queda del lote, no lo que entró: se reparte el stock del producto asumiendo que se vende primero lo que vence primero. La consulta lo calcula con funciones de ventana (`SUM() OVER`, `LEAST`/`GREATEST`, válidas en H2 y PostgreSQL) y repite la regla de `ProductLotAllocator`; `ExpiringProductsReportTest.sqlAndJavaAllocationAgree` comprueba que coincidan.
- Cada fila trae `daysToExpire` (negativo si ya venció) y `status`: `EXPIRED` (< 0), `TODAY` (0) o `EXPIRING`. Se calculan en el servicio con `LocalDate.now()` del servidor (zona del JVM), no en SQL.
- La ventana `days` es opcional: por defecto 30, acotada a 1..365. Máximo 500 filas.

### GET /api/v1/reports/expiring
- **Permisos**: Admin, Supervisor
- **Query params**: days (opcional, 1..365, default 30)
- **Response 200**: `[{ "productId": 1, "productName": "Leche entera 1L", "internalCode": "PROD-001", "lotId": 7, "lotCode": "L-2210", "expirationDate": "2026-11-15", "daysToExpire": 12, "lotRemaining": 24, "quantityAvailable": 60, "status": "EXPIRING" }]`. La UI vive en el Dashboard (tarjeta "Próximos a vencer").

### GET /api/v1/reports/expiring/pdf
- **Permisos**: Admin, Supervisor
- **Query params**: days (opcional, 1..365, default 30)
- **Response 200**: `application/pdf` (`Content-Disposition: inline; filename="vencimientos.pdf"`). Mismo contenido que `/expiring`: una fila por lote con producto, código, lote, fecha, estado, unidades que quedan del lote y stock total del producto; vencidos en rojo y los que vencen en 7 días o menos en ámbar. Sin lotes en la ventana, el PDF lo dice. Se dibuja con OpenPDF en `ExpiringReportPdfRenderer` (sin datos propios: reutiliza `getExpiringProductsReport`). La UI es el botón «Vencimientos (PDF)» de Inventario → Stock (Admin y Supervisor), con ventana de 30, 60 o 90 días.

### GET /api/v1/reports/profitability
- **Permisos**: Admin
- **Query params**: dateFrom, dateTo

### GET /api/v1/reports/purchases
- **Permisos**: Admin
- **Query params**: dateFrom, dateTo

### RF-REP-006 — Cierre de Caja
- **Prioridad**: Media
- Efectivo esperado en caja (ventas `CASH` del período más los abonos de fiado cobrados en efectivo; las ventas a fiado `CREDIT` no suman), total vendido por cada método de pago y desglose del efectivo por vendedor para rendir cuentas por cajero.

### GET /api/v1/reports/cash-closing
- **Permisos**: Admin
- **Query params**: dateFrom, dateTo
- **Response 200**: `CashClosingReportDto { dateFrom, dateTo, totalByPaymentMethod, expectedCash, cashBySeller, creditPaymentsByMethod }`. `creditPaymentsByMethod` son los abonos de fiado recibidos en el período por método de pago (`credit_movements` tipo `PAYMENT`); los de `CASH` entran en `expectedCash` y en `cashBySeller` de quien los cobró. La UI vive en `ReportsBento`.

## Modelo de Datos
Este módulo no posee tablas propias. Ejecuta queries de solo lectura sobre las tablas de sales, sale_items, sale_return_items, purchases, purchase_items, products, product_lots, inventory_movements y credit_movements (abonos del cierre de caja).

## Permisos
| Operación | Admin | Supervisor | Vendedor |
|---|---|---|---|
| Ver reportes | ✓ (todos) | ✓ (stock y vencimientos) | - |
