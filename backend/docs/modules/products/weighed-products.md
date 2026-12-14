<!-- spec-version: 0.3 (aprobada, P1 implementada) | last-updated: 2026-12-14 -->
# Módulo: Productos — Venta por peso (carnes, frutas y verduras)

> **Estado: spec aprobada (2026-12-14); P1 (backend base) implementada en `feat/weighed-products`, sin POS (P3) ni factura (P2).** Queda abierta solo la pregunta 1 (decimales y `KGM` en Alegra), que se resuelve en sandbox en la fase P2. Complementa `spec.md` (productos) y `presentations.md`. Los cambios que toquen ventas, compras, inventario, reportes y facturación se reflejarán en sus specs al implementar. Riesgo alto en dos frentes: contrato de la línea de venta y factura DIAN (cantidad decimal y unidad `KGM` sin validar en Alegra).

## Problema
Una carnicería, una frutería o un fruver vende por **kilo**: el cliente lleva 1,350 kg de carne molida a $28.500/kg y paga $38.475. Hoy el sistema no lo permite:
- El stock (`products.quantity_available`), las cantidades de venta, devolución, compra, lotes y combos son **enteros** (`INT`).
- El producto no tiene unidad de medida: la factura sale siempre con `94` (unidad) (`BillingCanonicalMapper`).
- El POS no lee balanzas ni las etiquetas que imprimen (EAN-13 que empieza por `2`).
- `presentations.md` dejó la venta a granel **fuera de alcance**.

El único truco posible hoy (crear el producto "en gramos" con precio por gramo) deja la factura con "1350 unidades", pierde precisión en el precio y obliga al cajero a escribir gramos a mano.

## Cómo lo resuelve el mercado (investigación, 2026-12-14)
- El producto se marca **"por peso"**, con su precio **por kilo**; la cantidad vendida es decimal y el stock baja en kilos (Odoo, Square, Lightspeed, Toast).
- El peso llega al POS de tres formas: **etiqueta de balanza** (lo más común en carnicería y fruver: la balanza imprime un EAN-13 con prefijo `2`, el código del producto y el peso o el precio), **balanza conectada** (USB/serial) o **peso digitado**.
- El formato de la etiqueta **no es único**: los dígitos del código y del valor dependen del fabricante, por eso los POS lo dejan **configurar** (Odoo: "nomenclatura de códigos").
- La balanza que se usa para vender debe cumplir el reglamento metrológico de la SIC (control de metrología legal). Es obligación del comerciante, no del software.

## Decisión de diseño

### Opción elegida: el stock de un producto por peso se guarda en **gramos enteros**
Es la misma regla de `presentations.md` ("el stock se guarda siempre en la unidad más pequeña") aplicada al peso: la unidad más pequeña de la carne es el gramo.

- `products.quantity_available`, `min_stock`, `sale_items.quantity`/`units`, `sale_return_items`, `purchase_items`, `product_lots` e `inventory` siguen siendo `INT`; en un producto por peso **cuentan gramos**.
- El `UPDATE` atómico de `adjustStock` **no cambia**: solo recibe gramos como delta. `StockConcurrencyTest` sigue siendo válido.
- Los **precios** (`sale_price`, `purchase_price`) de un producto por peso son **por kilo**. Guardarlos por gramo con 2 decimales perdería precisión ($12.345/kg = $12,345/g).
- Los productos que ya existen **no cambian**: la marca nace apagada.

### Opción descartada: cantidades decimales en todo el sistema
Pasar stock y cantidades a `NUMERIC(12,3)` hace la aritmética natural, pero cambia el tipo (`int` → `BigDecimal`) en las fachadas de products, inventory, sales, purchases, combos y reports, en los DTO que consume el frontend y en tablas grandes con datos (con las rarezas de H2 en `ALTER COLUMN`). Afecta a **todos** los productos para servir a unos pocos. Se descarta por riesgo y tamaño; se puede revisar si un día hace falta vender por metro o por litro con decimales.

### Costo de la opción elegida
Toda cuenta **precio × cantidad** de un producto por peso lleva `÷ 1000`. Hay que centralizarla en un solo lugar (RN-PESO-004) y auditar los reportes que multiplican precio por unidades (Riesgos, punto 3).

## Dependencias
- **Requiere**: products, inventory (sin cambios de tipo), settings (formato de etiqueta).
- **Requerido por**: sales, purchases, billing, reports, businesses, frontend POS, productos, inventario y compras.

## Reglas de Negocio

### RN-PESO-001 — Producto por Peso
- Campo nuevo `sold_by_weight` (por defecto `false`). Con `true`:
  - `quantity_available` y `min_stock` están en **gramos**;
  - `sale_price` y `purchase_price` son **por kilo**;
  - la pantalla muestra kilos con 3 decimales ("12,450 kg") y precios "/kg".
- Campo nuevo `scale_plu` (opcional, solo para productos por peso): el código con que la balanza identifica el producto. Solo dígitos, máximo 6, **único por tienda**.
- La marca se define al crear el producto. **No se puede cambiar** si el producto ya tiene ventas, compras o movimientos de inventario: cambiarla reinterpretaría el stock (unidades ↔ gramos). Para cambiarla se crea otro producto.
- Un producto por peso **no puede** ser componente de un combo ni tener presentaciones en esta versión (ver Fuera de alcance).

### RN-PESO-002 — Línea de Venta por Peso
- El cliente manda la línea como hoy: `productId` y `quantity`. En un producto por peso, **`quantity` son gramos**.
- Límites: de **1 g a 100.000 g** (100 kg) por línea (propuesta, pregunta 4). Fuera de ese rango → 400 "El peso debe estar entre 1 g y 100 kg".
- La línea guarda:
  - `quantity = units = gramos` (no hay factor de presentación);
  - `unit_price` = **precio por kilo** vigente;
  - `sold_by_weight = true` (copia: el historial no depende de la marca actual del producto);
  - `subtotal` según RN-PESO-003.
- El precio lo pone siempre el servidor desde el catálogo, como hoy.
- Dos líneas del mismo producto por peso en un tiquete (dos pesadas) se validan contra el stock **sumando sus gramos**, igual que RN-PRES-003.

### RN-PESO-003 — Redondeo del Precio
- `subtotal = redondear(precio_por_kilo × gramos ÷ 1000)` a **pesos enteros**, mitad hacia arriba. Ejemplo: 1.350 g × $28.500/kg = $38.475.
- Pesos enteros porque así imprime el precio la balanza y así se cobra en efectivo. *(Pregunta 3.)*
- El descuento del tiquete y la promoción se reparten como hoy (`spreadDiscount`): la línea por peso es una línea más.

### RN-PESO-004 — Una Sola Cuenta de Peso
- La cuenta gramos × precio por kilo vive en **un solo componente** del módulo `products`, expuesto en su fachada.
- La usan ventas, devoluciones, compras y reportes. Ningún servicio escribe `÷ 1000` por su cuenta.

### RN-PESO-005 — Devoluciones
- Se devuelve **en gramos**. Lo devolvible de la línea es `quantity − ya devuelto`.
- Repone esos gramos al stock con `DEVOLUCION_VENTA`, como hoy. El reembolso se prorratea con la regla actual (`chargedFor`), que ya trabaja sobre la cantidad de la línea.
- La pantalla de devolución pide kilos y envía gramos.

### RN-PESO-006 — Compras
- La línea de compra de un producto por peso lleva **gramos** en `quantity` y el **costo por kilo** en `unitCost`.
- Subtotal = `redondear(costo_por_kilo × gramos ÷ 1000)`.
- `purchase_price` del producto queda por kilo.
- Lotes con vencimiento en gramos, sin cambios de tipo.

### RN-PESO-007 — Inventario y Alertas
- Ajustes, conteos, kardex y lotes del producto por peso se registran en **gramos**; la pantalla los pide y los muestra en kilos.
- La alerta de stock bajo (`isLowStock`, backend y frontend) no cambia: compara gramos contra gramos.
- La merma (deshidratación, recorte) se registra con un ajuste de inventario con motivo, como cualquier ajuste. No hay módulo de desposte (Fuera de alcance).

### RN-PESO-008 — Facturación Electrónica (DIAN)
- Una línea por peso se factura en **kilos**:
  - cantidad = gramos ÷ 1000, con 3 decimales;
  - unidad **`KGM`**;
  - precio unitario neto = subtotal neto ÷ kilos.
- `InvoiceItemData.quantity` ya es `BigDecimal` y el mapper conserva el bruto cobrado (`grossLineTotal`), así que el total no cambia. Hoy `toInvoiceItems` divide por `item.quantity()`: para una línea por peso debe dividir por kilos, no por gramos.
- **Sin validar**: que Alegra y la DIAN acepten cantidad con decimales y `KGM`, y cómo validan `cantidad × precio` contra el total de la línea redondeado. Se prueba en el **sandbox de Alegra antes de emitir** una sola factura real con líneas por peso. *(Pregunta 1.)*
- Alternativa si Alegra rechaza decimales: facturar en **gramos** con unidad `GRM` y cantidad entera (el precio neto por gramo ya admite 12 decimales en el mapper).
- Notas crédito y débito siguen la línea original (misma unidad y cantidad).

### RN-PESO-009 — Etiqueta de Balanza (EAN-13 de peso variable)
- Cada tienda configura **un formato** de etiqueta (`ADMINISTRATOR`, en Ajustes), apagado por defecto:
  - `prefix`: dos dígitos, entre `20` y `29`;
  - `pluDigits`: entre 4 y 6;
  - `valueType`: `WEIGHT` (gramos) o `PRICE` (pesos);
  - `valueDigits`: los que quedan hasta 12; el dígito 13 es el verificador.
- Propuesta por defecto: `20` + PLU de 5 dígitos + peso en gramos de 5 dígitos + verificador.
- Al escanear, el POS:
  1. reconoce el prefijo;
  2. valida el dígito verificador EAN-13;
  3. busca el producto por `scale_plu`;
  4. agrega una línea con los gramos de la etiqueta.
- Un código con el prefijo que no cuadra (verificador malo, PLU desconocido, producto que no es por peso) muestra "Etiqueta de balanza no reconocida" y no agrega nada.
- Con `valueType = PRICE`: el POS calcula `gramos = redondear(precio × 1000 ÷ precio_por_kilo)` y el servidor cobra **su** precio (RN-PESO-002). Si el cobro difiere de la etiqueta en más de $50 (propuesta), el POS avisa "El precio del sistema no coincide con la etiqueta". **Se recomienda configurar la balanza para imprimir el peso**, no el precio. *(Pregunta 2.)*
- El formato se interpreta en el POS (es lectura de un código, como el código de barras de una presentación); el servidor valida el rango de gramos y pone el precio.
- La balanza se programa a mano con el mismo PLU. Exportar la lista de PLU a la balanza queda fuera de alcance.

### RN-PESO-010 — Asistente de Voz, Combos, Presentaciones, Lectura de Facturas
- **Asistente de voz**: no agrega productos por peso. Responde que se pesan en caja.
- **Combos y presentaciones**: no aceptan productos por peso (RN-PESO-001).
- **Lectura de facturas por foto** (`purchaseimports`): no crea ni compra productos por peso en esta versión. Sus líneas se cargan como compra manual.

### RN-PESO-011 — Caja y Promociones
- Sin cambios: el efectivo esperado suma los totales de venta. Las promociones son de monto fijo por tiquete (`promotions/spec.md`) y no dependen de cantidades.

## Requerimientos Funcionales

### RF-PESO-001 — Crear un Producto por Peso (`ADMINISTRATOR`, `SUPERVISOR`)
- El formulario tiene el interruptor "Se vende por peso (kg)":
  - Encendido, cambia las etiquetas a "Precio por kg", "Costo por kg", "Stock inicial (kg)" y "Stock mínimo (kg)", y muestra el campo "Código de balanza (PLU)".
  - Bloqueado, con aviso, cuando el producto ya tiene movimientos (RN-PESO-001).
- Los kilos se escriben con hasta 3 decimales y viajan como gramos.

### RF-PESO-002 — Vender por Peso en el POS
- La tarjeta del producto muestra "$28.500/kg" y el stock en kilos ("12,450 kg").
- Tocar la tarjeta (o encontrarla por nombre o código) abre **"Peso"**:
  - el cajero escribe los kilos (o gramos);
  - el diálogo muestra el valor estimado y el stock disponible.
- Escanear una etiqueta de balanza agrega la línea directamente (RN-PESO-009).
- La línea del tiquete muestra "1,350 kg × $28.500/kg — $38.475". Los botones +/− no aplican: tocar la cantidad reabre "Peso". Cada pesada es una línea propia.
- El tiquete impreso muestra el peso y el precio por kilo.

### RF-PESO-003 — Configurar la Etiqueta de Balanza (`ADMINISTRATOR`)
- Ajustes → POS → "Etiqueta de balanza":
  - interruptor, prefijo, dígitos de PLU, tipo y dígitos del valor;
  - un campo **"Probar código"** que decodifica un código de ejemplo y muestra PLU, producto, peso y precio antes de guardar.

### RF-PESO-004 — Comprar, Ajustar y Contar por Peso
- Compras, ajustes, conteos y devoluciones de un producto por peso piden **kilos** y envían gramos.
- Las listas (inventario, kardex, lotes, stock bajo, inventario del negocio) muestran kilos.

## API (compatible hacia atrás)
- `ProductDto`, `PosProductDto`, `CreateProductCommand`, `UpdateProductCommand`: campos nuevos `soldByWeight` (por defecto `false`) y `scalePlu`. Los consumidores actuales los ignoran. Implementado en P1.
- `SaleItemDto` y `PurchaseItemDto`: campo nuevo `soldByWeight`, para que el frontend muestre kilos. Implementado en P1. La línea de devolución (`SaleReturnItemDto`) **no** lo lleva: la hereda de la línea de venta por `saleItemId` (así no hace falta columna en `sale_return_items`).
- `TopProductDto` (más vendidos): campo nuevo `soldByWeight`; `quantitySold` son gramos en un producto por peso y el ranking ordena por kilos. Implementado en P1.
- `CreateSaleItemCommand` y la línea de compra **no cambian de forma**. En un producto por peso, `quantity` se interpreta en gramos. *(Riesgo 2.)*
- `GET`/`PUT /api/v1/settings` añade el bloque `scaleBarcode { enabled, prefix, pluDigits, valueType, valueDigits }`. Solo `ADMINISTRATOR` escribe; el POS lo lee.

## Modelo de Datos (migración `V76`, o la siguiente libre al implementar: `V75` ya la usa `feat/document-quota`)
- `products`:
  - `sold_by_weight BOOLEAN NOT NULL DEFAULT FALSE`;
  - `scale_plu VARCHAR(6) NULL`, con índice único con nombre `(store_id, scale_plu)` (los nulos no chocan).
- `sale_items`: `sold_by_weight BOOLEAN NOT NULL DEFAULT FALSE`.
- `purchase_items`: `sold_by_weight BOOLEAN NOT NULL DEFAULT FALSE`.
- `settings` (**no van en `V76`**: se agregan con P4, en la siguiente migración libre, cuando haya código que las use):
  - `scale_barcode_enabled BOOLEAN NOT NULL DEFAULT FALSE`;
  - `scale_barcode_prefix VARCHAR(2)`;
  - `scale_barcode_plu_digits INT`;
  - `scale_barcode_value_type VARCHAR(10)`;
  - `scale_barcode_value_digits INT`.
- Sin `CHECK … IN` (bug de H2): `value_type` y los rangos se validan en Java.

La migración es **aditiva**, con valores por defecto que dejan todo como hoy: **no hay backfill** ni se reescriben datos existentes.

## Riesgos
1. **Factura DIAN**: cantidad decimal y `KGM` sin validar en Alegra. Una factura rechazada en producción afecta al cliente final. Mitigación: sandbox antes de habilitar, alternativa `GRM` (RN-PESO-008).
2. **Contrato de la línea de venta y de compra**: `quantity` significa gramos en un producto por peso. Un cliente que no lo sepa venderá 1 g en vez de 1 kg. Hoy el único cliente es el POS (se despliega junto); el asistente de voz queda bloqueado (RN-PESO-010) y la venta sin conexión (`sales/offline-sales.md`, propuesta) debe heredar esta regla.
3. **Reportes que multiplican precio por unidades**: se multiplicarían ×1000 en productos por peso. Ya se conoce `ReportDaoJdbc` (rentabilidad: `(p.sale_price - p.purchase_price) * sold.units`). Hay que auditar uno a uno: reports, finance, businesses (`BusinessInventoryDao`, valor del inventario) y el frontend que calcule valores. Mitigación: RN-PESO-004 y un test por reporte con un producto por peso.
4. **Reportes de "unidades vendidas"** mezclan gramos con unidades si suman varios productos. Cada fila debe llevar su unidad, y los totales globales de unidades deben excluir los productos por peso o mostrarse aparte.
5. **Concurrencia**: sin cambios en el mecanismo, pero se repite el test de concurrencia con un producto por peso (deltas de gramos).

## Fases propuestas
- **P1 — Backend base**:
  - `V76`, campos del producto y reglas de RN-PESO-001;
  - venta y devolución en gramos, con la cuenta única (RN-PESO-004);
  - auditoría y corrección de reportes;
  - bloqueos en voz, combos y presentaciones.
  - Tests: precio y redondeo, suma de pesadas contra stock, devolución parcial, comportamiento sin cambios para productos por unidad, concurrencia.
  - **Hecho (2026-12-14)**, más lo que se adelantó: compras en gramos al costo por kilo (RN-PESO-006, sin presentación) y el bloqueo de factura electrónica de P2 (la facturación rechaza la venta antes de reservar número o cupo: "Las ventas con productos por peso todavía no se facturan electrónicamente: quedan como tiquete"). La lectura de facturas por foto rechaza una línea asociada a un producto por peso ("… se vende por peso: regístralo en Compras"). El asistente de voz no ofrece un producto por peso como candidato (tampoco en `POST /voice-sales/preview`), no lo agrega y no lo restaura desde el ticket del POS. Un producto que está en un combo no puede pasar a venderse por peso. La rentabilidad mantiene 2 decimales: solo la rama por peso divide por 1000. La concurrencia la sigue cubriendo `StockConcurrencyTest` (el `UPDATE` atómico no cambió).
  - Queda para P3: avisar al cajero en pantalla que la venta queda como tiquete; mostrar kilos en el inventario por sucursal (`BusinessInventoryDao` devuelve gramos); que el POS no mande líneas por peso al asistente.
- **P2 — Factura**:
  - prueba en sandbox de Alegra (decimales, `KGM`, redondeo);
  - mapper con kilos o la alternativa `GRM`.
  - Hasta cerrar P2, una venta con líneas por peso **no se factura electrónicamente** (queda como tiquete) y se avisa al cajero.
- **P3 — POS y producto**: formulario, tarjeta, diálogo "Peso", línea del tiquete, tiquete impreso, compras e inventario en kilos.
- **P4 — Etiqueta de balanza**: ajustes, decodificador con tests (`utils/scaleBarcode.js`) y escaneo en el POS.

**Fuera de alcance (por ahora):**
- balanza conectada al navegador (USB/serial);
- exportar los PLU a la balanza;
- desposte (canal → cortes, rendimiento y merma por corte);
- bandejas de peso fijo como presentación (encaja en el modelo: factor = gramos, pero se deja para después);
- productos por peso en combos;
- lectura de facturas por foto con decimales;
- venta por litro o por metro.

## Decisiones tomadas al aprobar la spec
Aprobado el 2026-12-14:
- **Diseño**: stock en gramos enteros y precios por kilo. Se descartan las cantidades decimales en todo el sistema.
- **Pregunta 2**: con una etiqueta que trae el precio, se cobra siempre el precio del sistema y el POS avisa si difiere de la etiqueta en más de $50.
- **Pregunta 3**: el subtotal se redondea a pesos enteros, mitad hacia arriba.
- **Pregunta 4**: cada línea admite de 1 g a 100 kg, igual para todas las tiendas.
- **Pregunta 5**: mientras P2 no esté cerrada, una venta con líneas por peso no se factura electrónicamente (queda como tiquete) y se avisa al cajero.

Queda abierta la pregunta 1.

## Preguntas abiertas
1. **¿Alegra acepta cantidad con 3 decimales y unidad `KGM`?** Se prueba en sandbox en P2. Si no, ¿se acepta facturar en gramos (`GRM`)?
2. **Etiqueta con precio:** ¿se cobra siempre el precio del sistema y se avisa si difiere de la etiqueta (propuesta), o se acepta el precio impreso por la balanza? Aceptarlo rompe la regla "los precios siempre vienen del servidor".
3. **Redondeo:** ¿pesos enteros (propuesta) o centavos?
4. **Límite por línea:** ¿1 g a 100 kg (propuesta) o se configura por tienda?
5. **Facturar mientras P2 no esté lista:** ¿se bloquea la factura electrónica de ventas con líneas por peso (propuesta) o se esconde la venta por peso hasta cerrar P2?

## Fuentes de la investigación
- Odoo: [balanza en el POS](https://www.odoo.com/documentation/19.0/applications/sales/point_of_sale/hardware_network/scale.html), [nomenclatura de códigos](https://www.odoo.com/documentation/17.0/applications/inventory_and_mrp/barcode/operations/barcode_nomenclature.html).
- Square: [vender por peso](https://squareup.com/help/article/6694-sell-items-by-weight), [etiquetas de balanza](https://squareup.com/help/us/es/article/7419).
- Toast: [artículos pesados y códigos embebidos](https://support.toasttab.com/es-US/article/Toast-for-Restaurant-Retail-Weighed-Items-Scales-and-Embedded-Barcodes).
- RMH: [EAN-13 para artículos pesados](https://docs.rmhpos.com/es/store-manager/manage-items/weighed-items/setting-up-ean-13-barcodes).
- GS1: [prefijos 20–29](https://www.gs1.org/docs/barcodes/SummaryOfGS1MOPrefixes20-29.pdf).
- DIAN: [anexo técnico de factura electrónica 1.9](https://www.dian.gov.co/impuestos/factura-electronica/Documents/Anexo-Tecnico-Factura-Electronica-de-Venta-vr-1-9.pdf).
- SIC: [reglamento técnico metrológico de balanzas](https://sedeelectronica.sic.gov.co/sites/default/files/normatividad/042018/RTM-BALANZAS-12Abril2018.pdf).
