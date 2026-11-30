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

/** Un descuento de línea solo se precarga si el total leído todavía no lo restó. */
function pendingDiscount({ quantity, unitPrice, lineTotal, discount }) {
  if (!discount || quantity == null || unitPrice == null || lineTotal == null) return '';
  return Math.abs(quantity * unitPrice - lineTotal) <= 1 ? String(discount) : '';
}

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
    unitsPerPackage: '1',
    amount: asText(line.lineTotal),
    discount: pendingDiscount(line),
    taxRate: asText(line.taxRate),
    newProduct: newProductDefaults(line.description, index, stamp),
  }));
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
      mode: productId ? 'existing' : '',
      source: suggestion.source ?? null,
      unitsPerPackage: String(suggestion.unitsPerPackage || 1),
      candidates: suggestion.candidates || [],
    };
  });
}

/** El descuento general solo se precarga cuando el subtotal confirma que las líneas todavía no lo tienen restado. */
export function suggestedInvoiceDiscount(draft) {
  const lines = draft?.lines || [];
  if (!draft?.discount || draft.subtotal == null) return '';
  if (lines.some((l) => l.discount || l.lineTotal == null)) return '';
  const sum = lines.reduce((total, l) => total + l.lineTotal, 0);
  return Math.abs(sum - draft.subtotal) <= 1 ? String(draft.discount) : '';
}

function lineProblem(header, row) {
  if (row.mode !== 'existing' && row.mode !== 'new') return 'elige un producto, créalo o excluye la línea.';
  if (row.mode === 'existing' && !row.productId) return 'elige el producto.';
  if (row.mode === 'new') {
    const p = row.newProduct;
    if (!p.internalCode.trim() || !p.name.trim() || !p.categoryId || !isAmount(p.salePrice)) {
      return 'completa código, nombre, categoría y precio de venta del producto nuevo.';
    }
  }
  if (!isWholePositive(row.quantity)) return 'la cantidad debe ser un número entero. Conviértela o excluye la línea.';
  if (!isWholePositive(row.unitsPerPackage)) return 'las unidades por empaque deben ser un número entero.';
  if (!isAmount(row.amount)) return 'escribe el valor de la línea.';
  if (row.discount !== '' && (!isAmount(row.discount) || Number(row.discount) > Number(row.amount))) {
    return 'el descuento no puede ser mayor que el valor.';
  }
  const converts = header.amountsIncludeTax !== header.costIncludesTax;
  if (converts && !isAmount(row.taxRate)) return 'indica el IVA (escribe 0 si no tiene).';
  return null;
}

/** El primer motivo por el que la revisión no se puede confirmar, o null. */
export function reviewProblem(header, rows) {
  if (!header.supplierId) return 'Elige el proveedor.';
  if (header.amountsIncludeTax === null || header.amountsIncludeTax === undefined) {
    return 'Indica si los valores de la factura incluyen IVA.';
  }
  if (header.invoiceDiscount !== '' && !isAmount(header.invoiceDiscount)) return 'Revisa el descuento general.';
  if (!rows.some((row) => !row.excluded)) return 'No hay líneas para ingresar al inventario.';
  for (const [index, row] of rows.entries()) {
    const problem = row.excluded ? null : lineProblem(header, row);
    if (problem) return `Línea ${index + 1}: ${problem}`;
  }
  return null;
}

export function buildCommand(readingToken, header, rows) {
  return {
    readingToken,
    supplierId: Number(header.supplierId),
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
        // Una línea excluida solo pesa en el reparto del descuento general.
        quantity: row.excluded ? null : asNumber(row.quantity),
        unitsPerPackage: row.excluded ? null : asNumber(row.unitsPerPackage),
        amount: isAmount(row.amount) ? Number(row.amount) : null,
        discount: isAmount(row.discount) ? Number(row.discount) : null,
        taxRate: isAmount(row.taxRate) ? Number(row.taxRate) : null,
        expirationDate: null,
        lotCode: null,
      };
    }),
  };
}
