<!-- spec-version: 1.7.1 | last-updated: 2026-12-12 -->
# Módulo: Ventas (Sales)

## Dependencias
- **Requiere**: products, services, inventory, customers, users, stores (tenancy)
- **Requerido por**: reports, billing (billing consume `SaleFacade` y escucha `SaleCompletedEvent`)

> `sales` **no** importa `billing` ni `settings`: la emisión electrónica se desacopla por el evento `SaleCompletedEvent` (ver RF-SALE-002).

## Reglas de Negocio

### RN-SALE-001 — Método de Pago
- El método de pago es uno de los códigos activos del catálogo dinámico `PAYMENT_METHODS` (`settings`), ej. `CASH`, `NEQUI`, `CARD`, `TRANSFER`. Por defecto `CASH`. Ya no está restringido solo a efectivo.
- **Limitación actual**: el código solo normaliza el texto (trim y mayúsculas, máx. 30 caracteres); **no** lo valida contra el catálogo, porque `sales` no depende de `settings`. Pendiente: validar vía `SettingsFacade`.

### RN-SALE-002 — Venta Original Inmutable; Devoluciones como Registro Aparte
- Una venta confirmada nunca se edita ni se elimina (sigue siendo el comprobante fiscal inmutable). Las devoluciones (`sale_returns`) son registros independientes ligados a la venta y a los `sale_items` puntuales devueltos: reponen stock y calculan el monto a reembolsar sin tocar la venta original. Ver RF-SALE-005.

### RN-SALE-003 — Aislamiento por Tienda
- Toda venta pertenece a una tienda (`store_id`, vía `TenantContext`). Un usuario solo ve y crea ventas de su propia tienda.

### RN-SALE-004 — Líneas de Producto o de Servicio
- Cada línea de venta es **un producto o un servicio**, nunca ambos ni ninguno (`CreateSaleItemCommand`: exactamente uno entre `productId` y `serviceId`; si no, 400). La BD lo garantiza con `CK_sale_items_target` (`item_type`).
- Una línea de **servicio** no valida existencias, no registra movimiento de inventario y exige que el servicio exista en la tienda (404 si no) y esté activo (400 si no). Ver `services/spec.md`.
- Cada línea guarda una **copia de lo facturado**: nombre (`item_name`), precio, IVA, y para servicios también `unit_measure_code` y `unspsc_code`. Editar o desactivar el servicio después no cambia la venta emitida. Las líneas anteriores a `V29` no tienen copia de nombre y se resuelven desde el producto.
- Una **devolución** de una línea de servicio solo reembolsa: no hay stock que reponer.
- Desde `V71` una línea también puede ser un **combo** (`comboId`, `item_type = COMBO`): exactamente uno entre `productId`, `serviceId` y `comboId`. Es UNA línea con el nombre, el precio y el IVA propio del combo; descuenta el stock de cada componente con un movimiento `VENTA` y guarda en `sale_item_components` las unidades que movió cada producto. Se devuelven combos completos, que reponen esas unidades. Ver `combos/spec.md` (RN-COMBO-005 a 007).

### RN-SALE-005 — Un Vendedor Solo Ve sus Ventas
- Un usuario con rol `SELLER` solo consulta las ventas que **él registró** (`sales.user_id`): `GET /sales` las filtra en la consulta, y `GET /sales/{id}`, `GET /sales/{id}/returns` y `POST /sales/{id}/returns` responden 404 si la venta es de otro vendedor. `ADMINISTRATOR` y `SUPERVISOR` ven las de todo el local.
- El Dashboard del vendedor se calcula solo con esas ventas (total, transacciones, ticket promedio, métodos de pago, ventas recientes y facturas validadas propias); no muestra stock, compras, vencimientos ni rankings. Al no tener reportes agregados, suma las ventas cargadas (hasta 1000 por período).
- Lo decide el backend por el rol de la sesión (`SaleFacade.restrictedSellerId()`), no la interfaz. Las facturas electrónicas siguen la misma regla (`billing/spec.md`, RN-BILL-020).

### RN-SALE-006 — Venta a Fiado
- Con `paymentMethod = CREDIT` la venta no recibe dinero: `cash_received` y `cash_change` quedan en cero y el total se suma a la deuda del cliente (`credit/spec.md`). Exige un cliente registrado (no el Cliente General) y acepta `creditDueDate` (fecha límite de pago; por defecto 30 días).
- Si el fiado supera el cupo del cliente, la venta completa se rechaza y se revierte (stock incluido). El stock y los servicios se tratan igual que en cualquier venta.
- Devolver una venta a fiado baja la deuda del cliente en vez de reembolsar dinero (RN-CRE-006). Las ventas pagadas con otro método no tocan la cuenta de fiado.
- Una venta a fiado queda en el reporte de ventas bajo su propio método `CREDIT`; no cuenta como efectivo.

### RN-SALE-007 — Venta por Presentación (paquete o unidad)
- `CreateSaleItemCommand.presentationId` es **opcional**: sin él la línea es la unidad suelta, como siempre. Con él, `quantity` cuenta presentaciones (lo que se factura) y el servidor toma de la presentación el precio y las unidades por presentación; el cliente nunca manda el precio. Si la presentación no existe, está inactiva o es de otro producto → 400.
- El stock se descuenta en **unidades sueltas** (`quantity × unidades por presentación`) con el mismo movimiento `VENTA` y el mismo `UPDATE` atómico: no hay sobreventa ni stock negativo (si quedan menos unidades que las que pide el paquete, 400 y nada se mueve).
- La línea guarda `presentation_id`, `presentation_name` (copia), `units` y como `item_name` "Producto — Paquete x20"; `unit_measure_code` toma el de la presentación si lo tiene.
- Una **devolución** se mide en la presentación vendida (lo devolvible es `quantity` de la línea) y repone `cantidad × unidades por presentación` unidades sueltas, aunque el paquete ya se haya abierto: las unidades vuelven al stock suelto. Se guarda en `sale_return_items.units`.
- Todo cálculo de unidades vendidas (más vendidos, rentabilidad) usa `sale_items.units`, no `quantity`.

### RN-INV-001 (ref: inventory/spec.md)
- No se puede vender más cantidad de la disponible en stock (aplica a líneas de producto). La reducción de stock es un `UPDATE` atómico y condicionado (`ProductFacade.adjustStock`, ver `inventory/spec.md`): dos ventas concurrentes del mismo producto se serializan y no pueden sobrevender.

**Productos por peso** (`../products/weighed-products.md`, P1): en una línea de un producto por peso `quantity` y `units` son gramos (1 g a 100 kg, "El peso debe estar entre 1 g y 100 kg"), `unitPrice` es el precio por kilo y el subtotal sale de `WeightPricing` (gramos × precio ÷ 1000, pesos enteros). La línea guarda `sold_by_weight`, no admite presentación ("Un producto por peso no se vende por presentación") y la devolución devuelve gramos con su parte del cobro. Hasta P2 esas ventas no se facturan electrónicamente.

## Requerimientos Funcionales

### RF-SALE-001 — Crear Venta (Punto de Venta)
- **Prioridad**: Alta (Bloqueante)
- **Criterios de Aceptación**:
  - Buscar productos por nombre, código interno o código de barras, y servicios por nombre o código (RN-SALE-004).
  - Cliente opcional (por defecto: "Cliente General").
  - Carrito: agregar/quitar productos, ajustar cantidad.
  - Validar stock disponible para cada ítem de producto (RN-INV-001); los servicios no tienen stock.
  - Cálculo en tiempo real: `Subtotal = Σ(Cantidad × Precio_Venta)`, `Total = Subtotal`.

### RF-SALE-002 — Registrar Venta (Efectivo, Cambio y Emisión Electrónica)
- **Prioridad**: Alta
- **Criterios de Aceptación**:
  - Campo obligatorio: cashReceived ≥ totalAmount.
  - Cálculo: `cashChange = cashReceived - totalAmount`.
  - Al confirmar:
    - Venta guardada (no existe columna ni enum de estado: una venta confirmada es inmutable).
    - Stock reducido atómicamente para cada ítem.
    - Movimiento de inventario tipo VENTA registrado.
    - Número de factura correlativo generado (ej. FACT-000001).
    - Se publica `SaleCompletedEvent` (siempre). Si `sendElectronicInvoice: true` (se sigue aceptando `sendToFactus`), `billing` lo escucha tras el commit (`@Async` + `AFTER_COMMIT`) y emite la factura electrónica DIAN; una falla del proveedor no afecta a la venta.
  - Idempotencia: el header `Idempotency-Key` (opcional, máx. 80 caracteres) evita duplicar la venta ante reenvíos; la misma clave devuelve la venta original.

### RF-SALE-003 — Generar Factura y Ticket POS
- **Prioridad**: Alta
- Contenido obligatorio: datos del negocio, nº factura, fecha/hora, cliente, ítems, total, recibido, cambio.
- El tiquete lleva el nombre del local, el NIT (`GET /api/v1/settings/branding`) y la fecha de la venta. Formato optimizado para ticketera térmica 58mm/80mm y enlace a factura electrónica si fue emitida.

### RF-SALE-004 — Consultar Historial de Ventas
- **Prioridad**: Alta
- Listado: nº factura, fecha, cliente, total, vendedor.
- Detalle expandible: factura original.
- Filtros: rango de fechas y cliente (`dateFrom`, `dateTo`, `customerId`). El filtro por vendedor (`userId`) **no está implementado**.

### RF-SALE-005 — Devolución de Venta
- **Prioridad**: Media
- Se selecciona una venta y una o más líneas (`sale_items`) puntuales a devolver, con cantidad ≤ lo vendido en esa línea menos lo ya devuelto previamente de esa misma línea.
- Repone stock del/los producto(s) devuelto(s) (movimiento de inventario) y calcula `total_refund`. Las líneas de servicio solo reembolsan, sin tocar inventario (RN-SALE-004).
- La venta original no se modifica; la devolución queda como registro propio (`sale_returns` / `sale_return_items`) con motivo (`reason`) opcional.

### RF-SALE-006 — Revisión de ventas (correcciones)
- Quien vende **reporta** una venta: cambiar el método de pago, cambiar el cliente, corregir sus productos o eliminarla, con un motivo. La venta no cambia hasta que se aprueba.
- Solo el `ADMINISTRATOR` ve las solicitudes (pestaña *Revisión* de Ventas), puede ajustar el valor pedido y **aprobar** o **rechazar**.
- Solo se corrige una venta si: su turno de caja **sigue abierto** (una venta sin turno no se puede corregir), no tiene devoluciones y no tiene factura electrónica en ningún estado. Se comprueba al solicitar y al aprobar.
- Una sola solicitud pendiente por venta.
- **Eliminar anula** (`sales.voided_at`): la venta se conserva, repone el stock (también el de los productos de un combo) y deja de sumar en caja, reportes, finanzas y paneles. Una venta anulada no admite devoluciones ni factura.
- Fiado: al anular, cambiar de cliente o dejar de ser fiado se revierte el cargo; si el cliente ya abonó parte y la deuda no alcanza, se rechaza.
- No se puede pasar una venta a pago mixto: se anula y se registra de nuevo.
- El método de pago pedido debe ser un valor activo de `PAYMENT_METHODS`. El cargo que genera una corrección queda a nombre de quien hizo la venta.
- Facturación bloquea la venta mientras reserva la factura y rechaza las anuladas; el tiquete de una venta anulada se imprime con *VENTA ANULADA*.
- La aprobación bloquea el turno de caja **al final**, en el mismo orden que una venta (productos y luego turno), para que no se crucen.
- Cada corrección aprobada queda en la auditoría (`Sale`).
- **Corregir productos** (`ITEMS`): la solicitud lleva todas las líneas que la venta debe tener (`items`, hasta 50; `requested_items`, `V82`). El administrador puede ajustarlas al aprobar. El total nunca se escribe a mano:
  - una línea que ya estaba conserva el precio al que se vendió; una nueva toma el precio de hoy del catálogo;
  - se conserva el valor del descuento del tiquete y se reparte otra vez; si ya no es menor que el total, se rechaza;
  - el inventario se mueve solo por la diferencia; en fiado se revierte el cargo y se crea por el nuevo total;
  - el efectivo recibido pasa a ser el nuevo total, sin cambio;
  - no aplica a ventas con pago mixto ni para dejar la venta sin líneas (para eso se elimina).
- Una solicitud **rechazada** se puede revisar de nuevo y aprobar, salvo que la venta tenga otra pendiente; las reglas anteriores (caja abierta, sin devoluciones ni factura) siguen aplicando. El rechazo anterior queda en la auditoría.

## Requerimientos No Funcionales

### RNF-SALE-001 — Rendimiento POS
- Búsqueda y agregación de producto por barcode < 100ms.

## API Endpoints

### POST /api/v1/sales
- **Permisos**: Admin, Supervisor, Vendedor
- **Request**:
  ```json
  {
    "customerId": 1, "cashReceived": 20.00, "paymentMethod": "CASH", "sendElectronicInvoice": false,
    "items": [{ "productId": 1, "quantity": 2 }, { "serviceId": 4, "quantity": 1 }]
  }
  ```
  Cada ítem lleva `productId` **o** `serviceId`. En la respuesta, cada ítem incluye `itemType` (`PRODUCT`/`SERVICE`), `serviceId`, `unitMeasureCode` y `unspscCode` (los dos últimos solo en servicios).
- **Response 201**:
  ```json
  {
    "id": 124, "invoiceNumber": "FACT-000124", "createdAt": "2026-07-07T10:48:00Z",
    "customerName": "Cliente General", "totalAmount": 8.10,
    "cashReceived": 20.00, "cashChange": 11.90, "sellerUsername": "vendedor1",
    "items": [{ "productName": "Coca Cola 350ml", "quantity": 2, "unitPrice": 1.80, "subtotal": 3.60 }]
  }
  ```
- **Headers opcionales**: `Idempotency-Key`.
- **Validación**: `items` no vacío y cada `quantity` > 0 (`@Valid` → 400).
- **Errores**: 400 (campos inválidos, efectivo insuficiente, **stock insuficiente**: hoy responde 400 porque el servicio lanza `IllegalArgumentException`; este spec decía 409 y el código no lo implementa), 404 (producto o cliente inexistente en el local)

### GET /api/v1/sales
- **Permisos**: Admin, Supervisor, Vendedor
- **Query params**: dateFrom, dateTo, customerId, page, size (sin tope máximo de `size`)

### GET /api/v1/sales/{id}
- **Permisos**: Admin, Supervisor, Vendedor
- Detalle completo con ítems

### POST /api/v1/sales/{id}/returns
- **Permisos**: Admin, Supervisor, Vendedor
- **Request**: `CreateSaleReturnCommand { reason, items: [{ saleItemId, quantity }] }` (RF-SALE-005).
- **Errores**: 400 (cantidad mayor a lo disponible por devolver), 404 (venta o línea inexistente).

### GET /api/v1/sales/{id}/returns
- **Permisos**: Admin, Supervisor, Vendedor. Lista las devoluciones de la venta.

### POST /api/v1/sales/{id}/corrections
- **Permisos**: Admin, Supervisor, Vendedor (el vendedor solo sobre sus ventas).
- **Request**: `{ type: PAYMENT_METHOD | CUSTOMER | ITEMS | VOID, paymentMethod?, customerId?, items?, reason }`; `items` usa la forma de las líneas de `POST /sales`.

### GET /api/v1/sales/corrections?status=&page=&size=
- **Permisos**: Admin. Solicitudes del local, más recientes primero.

### POST /api/v1/sales/corrections/{id}/approve · /reject
- **Permisos**: Admin. **Request**: `{ paymentMethod?, customerId?, items?, note? }`; al aprobar, el valor enviado reemplaza al pedido. Aprobar acepta solicitudes `PENDING` o `REJECTED`; rechazar, solo `PENDING`.
- **Errores**: 400 (no se cumplen las condiciones de RF-SALE-006 o ya fue revisada), 404.

## Modelo de Datos

### Tabla: `sale_correction_requests` (`V72`)
`store_id`, `sale_id`, `pending_sale_id` (único mientras está pendiente), `type`, `requested_payment_method`, `requested_customer_id`, `requested_items` (JSON, `V82`), `reason`, `status` (`PENDING`, `APPROVED`, `REJECTED`), quién y cuándo la pidió y la revisó, `review_note`. `sales` gana `voided_at` y `voided_by`.

### Tabla: `sales`
| Campo | Tipo | Restricciones |
|---|---|---|
| id | BIGINT | PK, Auto-increment |
| invoice_number | VARCHAR(50) | UNIQUE, NOT NULL |
| idempotency_key | VARCHAR(80) | NULLABLE, UNIQUE global (`UK_sales_idempotency_key`, `V5`) |
| store_id | BIGINT | FK → stores(id), NOT NULL |
| customer_id | BIGINT | FK → customers(id), NOT NULL |
| payment_method | VARCHAR(30) | NOT NULL, DEFAULT 'CASH' |
| total_amount | DECIMAL(12,2) | NOT NULL |
| cash_received | DECIMAL(12,2) | NOT NULL |
| cash_change | DECIMAL(12,2) | NOT NULL |
| user_id | BIGINT | FK → users(id), NOT NULL |
| created_at | TIMESTAMP | NOT NULL |

**Constraints**: FK_sales_customer, FK_sales_user, FK_sales_store, CK_sale_payment (`V32`): `payment_method = 'CREDIT' OR cash_received >= total_amount` (se exige también con tarjeta o transferencia; el fiado no recibe efectivo).

### Tabla: `sale_returns`
| Campo | Tipo | Restricciones |
|---|---|---|
| id | BIGINT | PK, Auto-increment |
| sale_id | BIGINT | FK → sales(id), NOT NULL |
| store_id | BIGINT | FK → stores(id), NOT NULL |
| user_id | BIGINT | FK → users(id), NOT NULL |
| reason | VARCHAR(255) | NULLABLE |
| total_refund | DECIMAL(12,2) | NOT NULL |
| created_at | TIMESTAMP | NOT NULL |

### Tabla: `sale_return_items`
| Campo | Tipo | Restricciones |
|---|---|---|
| id | BIGINT | PK, Auto-increment |
| sale_return_id | BIGINT | FK → sale_returns(id) ON DELETE CASCADE, NOT NULL |
| sale_item_id | BIGINT | FK → sale_items(id), NOT NULL |
| product_id | BIGINT | FK → products(id), NULLABLE desde `V29` (copia de sale_items.product_id; null si la línea era un servicio) |
| service_id | BIGINT | FK → services(id), NULLABLE (`V29`; copia de sale_items.service_id) |
| quantity | INT | NOT NULL |
| unit_price | DECIMAL(12,2) | NOT NULL |
| subtotal | DECIMAL(12,2) | NOT NULL |
| units | INT | NOT NULL (`V58`): unidades sueltas que repone la devolución |

### Tabla: `sale_items`
| Campo | Tipo | Restricciones |
|---|---|---|
| id | BIGINT | PK, Auto-increment |
| sale_id | BIGINT | FK → sales(id) ON DELETE CASCADE, NOT NULL |
| product_id | BIGINT | FK → products(id), NULLABLE desde `V29` (null si la línea es un servicio) |
| item_type | VARCHAR(10) | NOT NULL, DEFAULT 'PRODUCT' (`V29`): `PRODUCT` o `SERVICE` |
| service_id | BIGINT | FK → services(id), NULLABLE (`V29`) |
| item_name | VARCHAR(150) | NULLABLE (`V29`): copia del nombre facturado |
| unit_measure_code | VARCHAR(10) | NULLABLE (`V29`): unidad DIAN con que se facturó |
| unspsc_code | VARCHAR(50) | NULLABLE (`V29`): UNSPSC con que se facturó |
| quantity | INT | NOT NULL |
| unit_price | DECIMAL(12,2) | NOT NULL |
| subtotal | DECIMAL(12,2) | NOT NULL |
| tax_rate | DECIMAL(5,2) | NOT NULL, DEFAULT 0.00 (`V13`) |
| tax_amount | DECIMAL(12,2) | NOT NULL, DEFAULT 0.00 (`V13`) |
| presentation_id | BIGINT | NULLABLE (`V58`): presentación vendida; null = unidad suelta |
| presentation_name | VARCHAR(60) | NULLABLE (`V58`): copia del nombre |
| units | INT | NOT NULL (`V58`): unidades sueltas descontadas (`quantity` × unidades por presentación); en un combo, los combos vendidos |
| combo_id | BIGINT | FK → combos(id), NULLABLE (`V71`): combo vendido |

**Constraints** (`V29`, reescrito en `V71` con `CASE` por el bug de H2): `CK_sale_items_target`: `PRODUCT` exige solo `product_id`, `SERVICE` solo `service_id`, `COMBO` solo `combo_id`; cualquier otro `item_type` se rechaza. `FK_sale_items_service`, `FK_sale_items_combo`. **Índices**: `IDX_sale_items_service`, `IDX_sale_items_combo`.

### Tabla: `sale_item_components` (`V71`)
Copia de los productos que movió una línea de combo: `id`, `sale_item_id` (FK, NOT NULL), `product_id` (FK, NOT NULL), `presentation_id` (NULLABLE, la que usaba el combo), `units` (unidades sueltas que movió toda la línea). La usan las devoluciones y los reportes de unidades vendidas.

## Permisos
| Operación | Admin | Supervisor | Vendedor |
|---|---|---|---|
| Crear | ✓ | ✓ | ✓ |
| Leer | ✓ | ✓ | ✓ |
| Solicitar corrección | ✓ | ✓ | ✓ |
| Aprobar o rechazar (cambia pago/cliente o anula) | ✓ | - | - |

## Guardas del ticket
- `totalAmount` (opcional): el total que vio el cajero. Si no coincide con el de los precios actuales responde `409 PriceChanged` y no se registra nada.
- Reintento con la misma `Idempotency-Key`: devuelve la venta original solo si líneas, método de pago y cliente coinciden; si no, `409 SaleAlreadyRegistered` con el número de la venta ya registrada.

## Descuentos y pago con dos medios (V65, V66)

**Descuento.** `discountAmount` es un valor en dinero sobre todo el tiquete. El servidor lo reparte entre las líneas según su valor (acumulando, para que los centavos cuadren), así que `sale_items.subtotal` es lo cobrado y `unit_price` sigue siendo el precio de lista. Un `SELLER` no puede pasar del porcentaje de su local (`PUT /api/v1/settings/pos`, `maxSellerDiscountPercent`, 0 por defecto); `ADMINISTRATOR` y `SUPERVISOR` no tienen tope. Siempre debe quedar un total mayor que cero. `totalAmount`, si se envía, es el total ya descontado.

**Promoción (V74).** `promotionId` (opcional) aplica una promoción de monto fijo del local (`modules/promotions/spec.md`). El servidor toma su valor de `PromotionFacade.amountForSale` (el POS nunca manda el monto) y lo **suma** a `discountAmount`; `sales.discount_amount` guarda el total y se reparte igual. El tope del `SELLER` aplica solo a su descuento manual: la promoción ya la aprobó el administrador. Con las promociones apagadas → 400 "Las promociones están apagadas en este local"; de otro local → 404. Descuento manual + promoción debe quedar por debajo del total (400 "El descuento total debe ser menor que el total de la venta"). La venta no guarda qué promoción de tiquete se usó. Un reenvío con la misma `Idempotency-Key` compara el descuento manual más el valor actual de la promoción.

**Promoción de producto (V81).** Cada ítem de producto puede traer `productPromotionId`: una promoción de precio fijo (`modules/promotions/spec.md`, "Promociones de producto") ligada a ese producto y a esa presentación (o a la unidad suelta si no lleva `presentationId`). El servidor la valida con `PromotionFacade.priceForSale` (interruptor encendido, del local, vigente hoy, del mismo producto y presentación) y toma de ella el precio; el POS nunca manda el precio. La línea guarda `product_promotion_id`, `promotion_name` y `regular_unit_price` (el precio normal que reemplazó) y el nombre de la línea sale como `Producto — Presentación (Promoción)` cuando cabe en 150 caracteres, así el recibo y la factura dejan constancia. No aplica a servicios, combos ni productos por peso (400; no se ignora en silencio). Un reenvío con la misma `Idempotency-Key` también compara la promoción de cada línea. `SaleItemDto` expone `productPromotionId`, `promotionName` y `regularUnitPrice`.

**Pago mixto.** `payments` lleva de dos a cinco medios distintos, sin `CREDIT`, que suman el total; la venta queda con `payment_method = 'MIXED'` y una fila por parte en `sale_payments` (solo las ventas mixtas tienen filas). `cashReceived` es el efectivo entregado para la parte en `CASH` y el cambio se calcula sobre esa parte. Caja, reportes, finanzas y panel del negocio suman cada parte por su medio. Es un cobro en el momento: no hay abonos posteriores a una venta.

**Auditoría del pago mixto (V78).** Cada parte guarda `created_by` (quien cobró) y `created_at`; la API los expone como `recordedBy` y `createdAt` en `SaleDto.payments`, y el detalle de la venta los muestra. Las ventas anteriores heredaron el vendedor y la hora de su venta. Si una corrección cambia el método de pago de una venta mixta, las partes se borran de la venta, pero el registro de auditoría guarda lo que eran (`MIXED (CASH 500, NEQUI 700)`).

**POS.** Si el efectivo recibido no cubre el total, el cobro muestra lo que falta y ofrece los demás medios: el saldo queda en el medio elegido sin escribirlo. Un valor escrito en un medio no lo cambia; la parte en blanco es siempre el saldo.

**Devoluciones.** Se devuelve lo cobrado por las unidades (con su descuento), de modo que devolver una línea completa suma su subtotal exacto. En una venta mixta se devuelve primero en efectivo, hasta lo que se pagó en efectivo, y el resto por el otro medio.

**Facturación electrónica.** La factura sale con el precio ya descontado (no como descuento aparte) y, en una venta mixta, con **todos** sus medios de pago: `payments` lleva una entrada por código DIAN distinto, la de mayor valor primero (NEQUI y DAVIPLATA son ambos `42` y cuentan una vez). Probado en el sandbox de Alegra (el XML aceptado trae un `PaymentMeansCode` por medio); el documento no lleva el monto por medio, solo cuáles se usaron. La nota crédito de una venta mixta (`createFromSale`) también lista todos sus medios, con el monto de cada uno en la solicitud y las partes del mismo código DIAN sumadas; el XML aceptado trae un `PaymentMeansCode` por medio (probado en el sandbox). La nota débito y las notas creadas a mano siguen con un solo medio.

## Bono (V83)

Si `promotionId` es un bono, la venta lo valida y guarda `voucher_name`. Reglas en `modules/promotions/spec.md`, "Bonos".
