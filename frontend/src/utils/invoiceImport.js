// Estado de la revisión de una factura leída de fotos. El costo lo calcula el backend; aquí solo se decide qué se
// precarga, qué falta y qué se envía. Los campos se guardan como texto para no perder lo que la persona escribe.

const asText = (value) => (value === null || value === undefined ? '' : String(value));
const asNumber = (value) => (asText(value).trim() === '' ? null : Number(value));
const isWholePositive = (value) => {
  const n = asNumber(value);
  return n !== null && Number.isInteger(n) && n > 0;
};
const isAmount = (value) => {
  const n = asNumber(value);
  return n !== null && Number.isFinite(n) && n >= 0;
};

export const newProductDefaults = (description, index, stamp = Date.now()) => ({
  internalCode: `FAC-${stamp.toString(36).toUpperCase()}-${index + 1}`,
  name: (description || '').slice(0, 100),
  categoryId: '',
  salePrice: '',
  barcode: '',
});

// El precio unitario suele venir redondeado: se tolera 0,1 %, con un mínimo de un peso.
const close = (a, b) => Math.abs(a - b) <= Math.max(1, Math.abs(b) * 0.001);

/** De dos explicaciones posibles, solo decide cuando exactamente una cuadra; si no, '' para que decida la persona. */
function stillToSubtract(discount, alreadySubtracted, pending) {
  if (alreadySubtracted === pending) return '';
  return pending ? String(discount) : '0';
}

/** Cuánto del descuento de la línea falta restar del total leído: el descuento, '0' o '' si no se puede saber. */
function pendingDiscount({ quantity, unitPrice, lineTotal, discount }) {
  if (!discount || quantity == null || unitPrice == null || lineTotal == null) return '';
  const gross = quantity * unitPrice;
  return stillToSubtract(discount, close(lineTotal, gross - discount), close(lineTotal, gross));
}

// "X 50 UND", "X8UND", "/12UND": un número seguido de una palabra de unidades.
const COUNTED_PACK = /(\d{1,4})\s*(?:UNIDADES|UNIDAD|UNDS|UNID|UND|UN)(?![A-Z])/g;
// "X12" o "X 100" sin palabra: solo si no es un peso, un volumen, una medida ni un decimal.
const BARE_PACK = /(?<![A-Z])X\s*(\d{1,4})(?!\d|\s*[.,]\d|\s*(?:GRS?|G|KG|MG|ML|CC|CL|LTS?|L|OZ|LBS?|CM|MM|MTS?|M|W|V)(?![A-Z]))/g;

/**
 * Cuántas unidades dice la descripción que trae un empaque, o null. Es solo una pista: "12UND" puede ser la
 * presentación de una caja que se compró suelta, así que nunca se aplica sin que la persona elija.
 */
export function detectPackSize(description) {
  const text = (description || '').toUpperCase();
  const matches = [...text.matchAll(COUNTED_PACK)];
  const found = matches.length > 0 ? matches : [...text.matchAll(BARE_PACK)];
  const size = Number(found.at(-1)?.[1]);
  return size > 1 ? size : null;
}

/** Las dos formas de ingresar una línea con empaque: suelta o multiplicada. Vacío si no menciona empaque. */
export function packOptions(row) {
  if (!row.packSize) return [];
  const quantity = isWholePositive(row.quantity) ? Number(row.quantity) : null;
  const value = isAmount(row.amount) ? Number(row.amount) - (Number(row.discount) || 0) : null;
  return [1, row.packSize].map((units) => {
    const totalUnits = quantity === null ? null : quantity * units;
    return { units, totalUnits, unitValue: totalUnits === null || value === null ? null : value / totalUnits };
  });
}

/** Sin una elección recordada, una línea que menciona un empaque queda sin unidades hasta que la persona elija. */
const undecidedUnits = (packSize) => (packSize ? '' : '1');

export function buildRows(draft, stamp = Date.now()) {
  return (draft?.lines || []).map((line, index) => ({
    description: line.description,
    excluded: false,
    mode: '', // '' sin decidir | 'existing' | 'new'
    productId: null,
    source: null,
    candidates: [],
    touched: false,
    quantity: asText(line.quantity),
    unit: line.unit || '',
    packSize: detectPackSize(line.description),
    unitsPerPackage: undecidedUnits(detectPackSize(line.description)),
    unitsChosen: false,
    newSalePrice: '', // solo para un producto existente; vacío conserva el precio actual
    amount: asText(line.lineTotal),
    discount: pendingDiscount(line),
    readDiscount: line.discount || null,
    taxRate: asText(line.taxRate),
    newProduct: newProductDefaults(line.description, index, stamp),
  }));
}

/** Valor del selector de proveedor para crear uno que todavía no existe. */
export const NEW_SUPPLIER = 'new';

/** Quita lo que sugirió otro proveedor, sin tocar las filas que la persona ya decidió. */
export const clearSuggestions = (rows) => applyMatch(rows, {
  lines: rows.map((row) => ({ productId: null, unitsPerPackage: 1, candidates: row.candidates })),
});

/** Lo que la persona eligió manda; después, lo recordado del proveedor. Un nombre igual no decide el empaque. */
function suggestedUnits(row, suggestion) {
  if (row.unitsChosen) return row.unitsPerPackage;
  return suggestion.source === 'REMEMBERED'
    ? String(suggestion.unitsPerPackage || 1)
    : undecidedUnits(row.packSize);
}

/** Aplica las sugerencias sin pisar las filas que la persona ya decidió. */
export function applyMatch(rows, match) {
  return rows.map((row, index) => {
    const suggestion = match?.lines?.[index];
    if (!suggestion) return row;
    if (row.touched) return { ...row, candidates: suggestion.candidates || [] };
    const productId = suggestion.productId ?? null;
    return {
      ...row,
      productId,
      // Un precio escrito era para el producto anterior.
      newSalePrice: productId === row.productId ? row.newSalePrice : '',
      mode: productId ? 'existing' : '',
      source: suggestion.source ?? null,
      unitsPerPackage: suggestedUnits(row, suggestion),
      candidates: suggestion.candidates || [],
    };
  });
}

/**
 * Cuánto del descuento general falta restar, comparando las líneas con lo que se paga (el total, sin el IVA si las
 * líneas no lo incluyen). Devuelve el descuento, '0' si ya está restado, o '' si no se puede saber.
 */
export function suggestedInvoiceDiscount(draft) {
  const lines = draft?.lines || [];
  if (!draft?.discount || lines.some((l) => l.lineTotal == null)) return '';
  const pending = lines.map((l) => (l.discount ? pendingDiscount(l) : '0'));
  if (pending.includes('')) return '';

  // Un descuento general igual a la suma de los de línea puede ser una repetición u otro descuento: decide el total.
  const { total, tax, pricesIncludeTax } = draft;
  if (total == null || pricesIncludeTax == null || (!pricesIncludeTax && tax == null)) return '';
  const paid = pricesIncludeTax ? total : total - tax;
  const sum = lines.reduce((acc, l, index) => acc + l.lineTotal - Number(pending[index]), 0);
  return stillToSubtract(draft.discount, close(sum, paid), close(sum - draft.discount, paid));
}

/** El producto que muestra una fila: lo que la persona eligió en ella o, si no, el que se pueda consultar. */
export function productForRow(row, findProduct) {
  if (!row.productId) return null;
  return row.picked?.id === row.productId ? row.picked : findProduct(row.productId);
}

/** Qué le falta a una línea. Con `prices: false` no mira precios de venta: eso es del último paso. */
export function lineProblem(header, row, isShown, { prices = true } = {}) {
  if (row.mode !== 'existing' && row.mode !== 'new') return 'elige un producto, créalo o excluye la línea.';
  // Nunca se ingresa mercancía a un producto que la persona no está viendo.
  if (row.mode === 'existing' && (!row.productId || !isShown(row))) return 'elige el producto.';
  if (row.mode === 'new') {
    const p = row.newProduct;
    if (!p.internalCode.trim() || !p.name.trim() || !p.categoryId || (prices && !isAmount(p.salePrice))) {
      return prices
        ? 'completa código, nombre, categoría y precio de venta del producto nuevo.'
        : 'completa nombre, categoría y código interno del producto nuevo.';
    }
  }
  if (!isWholePositive(row.quantity)) return 'la cantidad debe ser un número entero. Conviértela o excluye la línea.';
  if (row.packSize && row.unitsPerPackage === '') {
    return `elige cómo entra el empaque: 1 o ${row.packSize} unidades.`;
  }
  if (!isWholePositive(row.unitsPerPackage))return 'las unidades por empaque deben ser un número entero.';
  if (!isAmount(row.amount)) return 'escribe el valor de la línea.';
  if (row.readDiscount && row.discount === '') {
    return 'la factura muestra un descuento: escribe cuánto falta restar (0 si el valor ya lo tiene restado).';
  }
  if (prices && row.mode === 'existing' && asText(row.newSalePrice) !== '' && !isAmount(row.newSalePrice)) {
    return 'revisa el precio de venta nuevo.';
  }
  if (row.discount !== '' && (!isAmount(row.discount) || Number(row.discount) > Number(row.amount))) {
    return 'el descuento no puede ser mayor que el valor.';
  }
  const converts = header.amountsIncludeTax !== header.costIncludesTax;
  if (converts && !isAmount(row.taxRate)) return 'indica el IVA (escribe 0 si no tiene).';
  return null;
}

/** Qué falta en los datos generales de la factura, o null. */
export function headerProblem(header) {
  if (!header.supplierId) return 'Elige el proveedor.';
  if (header.supplierId === NEW_SUPPLIER
    && (!header.newSupplier?.companyName?.trim() || !header.newSupplier?.taxId?.trim())) {
    return 'Completa el nombre y el NIT del proveedor nuevo.';
  }
  if (header.amountsIncludeTax === null || header.amountsIncludeTax === undefined) {
    return 'Indica si los valores de la factura incluyen IVA.';
  }
  if (header.readDiscount && header.invoiceDiscount === '') {
    return 'La factura muestra un descuento general: escribe cuánto falta restar (0 si ya está restado).';
  }
  if (header.invoiceDiscount !== '' && !isAmount(header.invoiceDiscount)) return 'Revisa el descuento general.';
  return null;
}

/** El primer motivo por el que la revisión no se puede confirmar, o null. */
export function reviewProblem(header, rows, isShown = () => true) {
  const general = headerProblem(header);
  if (general) return general;
  if (!rows.some((row) => !row.excluded)) return 'No hay líneas para ingresar al inventario.';
  for (const [index, row] of rows.entries()) {
    const problem = row.excluded ? null : lineProblem(header, row, isShown);
    if (problem) return `Línea ${index + 1}: ${problem}`;
  }
  return null;
}

const typedPrice = (row) => (!row.excluded && row.mode === 'existing' && isAmount(row.newSalePrice)
  ? Number(row.newSalePrice) : null);

/** Lo escrito en otras líneas del mismo producto; el backend aplica un solo precio por producto. */
function typedPrices(rows, productId) {
  return rows.filter((other) => other.productId === productId).map(typedPrice).filter((price) => price !== null);
}

/** El precio de venta con el que quedará el producto de una línea, o null si todavía no se sabe. */
export function salePriceOf(row, rows, product) {
  if (row.mode === 'new') return isAmount(row.newProduct.salePrice) ? Number(row.newProduct.salePrice) : null;
  if (row.mode !== 'existing') return null;
  return typedPrice(row) ?? typedPrices(rows, row.productId)[0] ?? product?.salePrice ?? null;
}

/** El primer precio que impide confirmar, o null. `costs` es null mientras no estén calculados. */
export function priceProblem(rows, costs, productOf) {
  for (const [index, row] of rows.entries()) {
    if (row.excluded) continue;
    const line = `Línea ${index + 1}: `;
    // Se señala la línea que contradice a una anterior, como hace el backend.
    if (row.mode === 'existing' && new Set(typedPrices(rows.slice(0, index + 1), row.productId)).size > 1) {
      return `${line}el mismo producto tiene dos precios de venta distintos.`;
    }
    const cost = costs?.[index] ?? null;
    const price = salePriceOf(row, rows, productOf(row));
    if (cost !== null && price !== null && price < cost) {
      return `${line}el precio de venta queda por debajo del costo.`;
    }
  }
  return null;
}

/** Ganancia sobre el costo; sin porcentaje si el costo es cero. */
export function gainOf(salePrice, cost) {
  if (salePrice === null || cost === null || cost === undefined) return null;
  const value = salePrice - cost;
  return { value, percent: cost > 0 ? Math.round((value / cost) * 100) : null };
}

/** Los números de una línea tal como los recibe el backend. */
const lineAmounts = (row) => ({
  // Una línea excluida solo pesa en el reparto del descuento general.
  quantity: row.excluded ? null : asNumber(row.quantity),
  unitsPerPackage: row.excluded ? null : asNumber(row.unitsPerPackage),
  amount: isAmount(row.amount) ? Number(row.amount) : null,
  discount: isAmount(row.discount) ? Number(row.discount) : null,
  taxRate: isAmount(row.taxRate) ? Number(row.taxRate) : null,
});

/** Lo que se envía para calcular los costos: el cálculo es del backend. */
export const costsRequest = (header, rows) => ({
  amountsIncludeTax: header.amountsIncludeTax,
  invoiceDiscount: asNumber(header.invoiceDiscount),
  items: rows.map((row) => ({ excluded: row.excluded, ...lineAmounts(row) })),
});

export function buildCommand(readingToken, header, rows) {
  return {
    readingToken,
    supplierId: header.supplierId === NEW_SUPPLIER ? null : Number(header.supplierId),
    newSupplier: header.supplierId === NEW_SUPPLIER ? {
      companyName: header.newSupplier.companyName.trim(),
      taxId: header.newSupplier.taxId.trim(),
    } : null,
    invoiceNumber: header.invoiceNumber.trim() || null,
    costIncludesTax: header.costIncludesTax,
    amountsIncludeTax: header.amountsIncludeTax,
    invoiceDiscount: asNumber(header.invoiceDiscount),
    items: rows.map((row) => {
      const p = row.newProduct;
      const isNew = !row.excluded && row.mode === 'new';
      return {
        description: row.description,
        excluded: row.excluded,
        productId: !row.excluded && row.mode === 'existing' ? row.productId : null,
        newProduct: isNew ? {
          internalCode: p.internalCode.trim(),
          name: p.name.trim(),
          categoryId: Number(p.categoryId),
          subcategoryId: null,
          salePrice: Number(p.salePrice),
          barcode: p.barcode.trim() || null,
        } : null,
        ...lineAmounts(row),
        expirationDate: null,
        lotCode: null,
        newSalePrice: typedPrice(row),
      };
    }),
  };
}
