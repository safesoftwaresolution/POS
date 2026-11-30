import { describe, it, expect } from 'vitest';
import {
  buildRows, applyMatch, suggestedInvoiceDiscount, reviewProblem, buildCommand, productForRow,
  clearSuggestions, NEW_SUPPLIER,
} from './invoiceImport';

const draftLine = (extra = {}) => ({
  description: 'GASEOSA X12', quantity: 2, unitPrice: 10000, lineTotal: 20000, taxRate: 19, discount: null, ...extra,
});

const ready = (extra = {}) => ({
  ...buildRows({ lines: [draftLine()] })[0], mode: 'existing', productId: 5, ...extra,
});

const header = { supplierId: '3', invoiceNumber: 'FE-1', amountsIncludeTax: false, costIncludesTax: true, invoiceDiscount: '' };

describe('buildRows', () => {
  it('fills a row with what was read and leaves unknown values empty', () => {
    const [row] = buildRows({ lines: [draftLine({ quantity: null, lineTotal: null })] });
    expect(row.quantity).toBe('');
    expect(row.amount).toBe('');
    expect(row.unitsPerPackage).toBe('1');
    expect(row.excluded).toBe(false);
  });

  it('keeps a decimal quantity exactly as read', () => {
    expect(buildRows({ lines: [draftLine({ quantity: 2.5 })] })[0].quantity).toBe('2.5');
  });

  it('subtracts a line discount only when the line total is still gross', () => {
    const gross = buildRows({ lines: [draftLine({ discount: 1000 })] })[0];
    const alreadyNet = buildRows({ lines: [draftLine({ discount: 1000, lineTotal: 19000 })] })[0];
    expect(gross.discount).toBe('1000');
    expect(alreadyNet.discount).toBe('0');
  });

  it('accepts the cents lost when the unit price is rounded', () => {
    const [row] = buildRows({ lines: [draftLine({ quantity: 1000, unitPrice: 12.35, lineTotal: 12346, discount: 500 })] });
    expect(row.discount).toBe('500');
  });

  it('never drops a discount it cannot place: it leaves it for the person to decide', () => {
    const [unknown] = buildRows({ lines: [draftLine({ unitPrice: null, discount: 3000 })] });
    expect(unknown).toMatchObject({ discount: '', readDiscount: 3000 });
    expect(reviewProblem(header, [{ ...unknown, mode: 'existing', productId: 5 }])).toMatch(/Línea 1.*descuento/);
  });
});

describe('applyMatch', () => {
  it('applies suggestions but never overrides a row the person already decided', () => {
    const rows = buildRows({ lines: [draftLine(), draftLine()] });
    rows[1] = { ...rows[1], touched: true, mode: 'new' };
    const match = { lines: [
      { productId: 5, source: 'REMEMBERED', unitsPerPackage: 12, candidates: [] },
      { productId: 6, source: 'EXACT_NAME', unitsPerPackage: 1, candidates: [] },
    ] };

    const result = applyMatch(rows, match);

    expect(result[0]).toMatchObject({ mode: 'existing', productId: 5, unitsPerPackage: '12', source: 'REMEMBERED' });
    expect(result[1]).toMatchObject({ mode: 'new', productId: null });
  });

  it('clears an earlier suggestion when the new supplier has none', () => {
    const rows = [{ ...ready(), source: 'REMEMBERED', unitsPerPackage: '12', touched: false }];
    const [row] = applyMatch(rows, { lines: [{ productId: null, unitsPerPackage: 1, candidates: [] }] });
    expect(row).toMatchObject({ mode: '', productId: null, unitsPerPackage: '1', source: null });
  });
});

describe('suggestedInvoiceDiscount', () => {
  const draft = (extra) => ({
    discount: 1000, tax: 1710, total: 10710, pricesIncludeTax: false,
    lines: [draftLine({ quantity: 1, unitPrice: null, lineTotal: 10000 })], ...extra,
  });

  it('suggests what is still to be subtracted according to the total to pay', () => {
    // 10000 of lines, but 9000 + 1710 is what is paid.
    expect(suggestedInvoiceDiscount(draft())).toBe('1000');
  });

  it('suggests nothing more when the lines already add up to the total', () => {
    const net = draft({ subtotal: 9000, lines: [draftLine({ unitPrice: null, lineTotal: 9000 })] });
    expect(suggestedInvoiceDiscount(net)).toBe('0');
  });

  it('works with prices that include tax', () => {
    expect(suggestedInvoiceDiscount(draft({ pricesIncludeTax: true, total: 9000 }))).toBe('1000');
  });

  it('knows a header discount that only repeats the line discounts', () => {
    const lines = [draftLine({ quantity: 1, unitPrice: 10000, lineTotal: 10000, discount: 1000 })];
    expect(suggestedInvoiceDiscount(draft({ lines }))).toBe('0');
  });

  it('does not take equal amounts as a repetition when the total says otherwise', () => {
    const lines = [draftLine({ quantity: 1, unitPrice: 10000, lineTotal: 10000, discount: 1000 })];
    expect(suggestedInvoiceDiscount(draft({ lines, pricesIncludeTax: true, total: 8000 }))).toBe('1000');
    expect(suggestedInvoiceDiscount(draft({ lines, total: null }))).toBe('');
  });

  it('leaves it empty when it cannot tell, and the review asks for it', () => {
    for (const extra of [{ total: null }, { tax: null }, { pricesIncludeTax: null }, { total: 5000 }]) {
      expect(suggestedInvoiceDiscount(draft(extra))).toBe('');
    }
    expect(reviewProblem({ ...header, readDiscount: 1000 }, [ready()])).toMatch(/descuento/);
    expect(reviewProblem({ ...header, readDiscount: 1000, invoiceDiscount: '0' }, [ready()])).toBeNull();
  });

  it('is empty without a discount', () => {
    expect(suggestedInvoiceDiscount(draft({ discount: null }))).toBe('');
  });
});

describe('reviewProblem', () => {
  it('accepts a complete review', () => {
    expect(reviewProblem(header, [ready()])).toBeNull();
  });

  it('requires the supplier and the tax basis', () => {
    expect(reviewProblem({ ...header, supplierId: '' }, [ready()])).toMatch(/proveedor/);
    expect(reviewProblem({ ...header, amountsIncludeTax: null }, [ready()])).toMatch(/IVA/);
  });

  it('asks to fix or exclude a decimal quantity instead of rounding it', () => {
    expect(reviewProblem(header, [ready({ quantity: '2.5' })])).toMatch(/Línea 1.*entero/);
    expect(reviewProblem(header, [ready({ quantity: '2.5', excluded: true }), ready()])).toBeNull();
  });

  it('requires a product, or the complete data of a new one', () => {
    expect(reviewProblem(header, [ready({ mode: '', productId: null })])).toMatch(/producto/);
    const incomplete = ready({ mode: 'new', productId: null });
    expect(reviewProblem(header, [incomplete])).toMatch(/producto nuevo/);
  });

  it('requires the tax rate only when it has to be added or removed', () => {
    expect(reviewProblem(header, [ready({ taxRate: '' })])).toMatch(/IVA/);
    expect(reviewProblem({ ...header, amountsIncludeTax: true }, [ready({ taxRate: '' })])).toBeNull();
  });

  it('does not let a product that is not on screen be received', () => {
    expect(reviewProblem(header, [ready()], () => false)).toMatch(/Línea 1.*producto/);
    expect(reviewProblem(header, [ready()], (row) => row.productId === 5)).toBeNull();
  });

  it('judges visibility row by row: a product picked in one line does not show it in another', () => {
    const suggested = ready({ productId: 230 });
    const picked = ready({ productId: 230, picked: { id: 230, name: 'Elegido' } });
    const isShown = (row) => productForRow(row, () => null) !== null;

    expect(reviewProblem(header, [suggested, picked], isShown)).toMatch(/Línea 1.*producto/);
    expect(reviewProblem(header, [picked], isShown)).toBeNull();
  });

  it('ignores an earlier pick that is not the product of the row', () => {
    const row = ready({ productId: 6, picked: { id: 5, name: 'Anterior' } });
    expect(productForRow(row, (id) => ({ id, name: 'Actual' }))).toMatchObject({ id: 6 });
  });

  it('needs at least one line to receive', () => {
    expect(reviewProblem(header, [ready({ excluded: true })])).toMatch(/inventario/);
  });
});

describe('a new supplier', () => {
  const creating = (newSupplier) => ({ ...header, supplierId: NEW_SUPPLIER, newSupplier });

  it('needs its name and tax id', () => {
    expect(reviewProblem(creating({ companyName: 'Luchos', taxId: ' ' }), [ready()])).toMatch(/NIT/);
    expect(reviewProblem(creating({ companyName: '', taxId: '901' }), [ready()])).toMatch(/nombre/);
    expect(reviewProblem(creating({ companyName: 'Luchos', taxId: '901043766-6' }), [ready()])).toBeNull();
  });

  it('is sent instead of a supplier id', () => {
    const command = buildCommand('token', creating({ companyName: ' Luchos ', taxId: ' 901043766-6 ' }), [ready()]);
    expect(command.supplierId).toBeNull();
    expect(command.newSupplier).toEqual({ companyName: 'Luchos', taxId: '901043766-6' });
  });

  it('is not sent when an existing supplier is chosen', () => {
    const command = buildCommand('token', { ...header, newSupplier: { companyName: 'x', taxId: '1' } }, [ready()]);
    expect(command).toMatchObject({ supplierId: 3, newSupplier: null });
  });
});

describe('clearSuggestions', () => {
  it('forgets what another supplier suggested but keeps what the person decided', () => {
    const rows = [
      { ...ready(), source: 'REMEMBERED', unitsPerPackage: '12', touched: false },
      { ...ready(), touched: true, unitsPerPackage: '50' },
    ];
    const [suggested, decided] = clearSuggestions(rows);
    expect(suggested).toMatchObject({ productId: null, mode: '', unitsPerPackage: '1', source: null });
    expect(decided).toMatchObject({ productId: 5, unitsPerPackage: '50' });
  });
});

describe('buildCommand', () => {
  it('sends only the data of the chosen option, as numbers', () => {
    const newProduct = { internalCode: ' F-1 ', name: ' Cola ', categoryId: '2', salePrice: '1500', barcode: '' };
    const command = buildCommand('token', header, [
      ready(),
      ready({ mode: 'new', productId: 9, newProduct }),
    ]);

    expect(command).toMatchObject({ readingToken: 'token', supplierId: 3, invoiceDiscount: null });
    expect(command.items[0]).toMatchObject({ productId: 5, newProduct: null, quantity: 2, amount: 20000, taxRate: 19 });
    expect(command.items[1].productId).toBeNull();
    expect(command.items[1].newProduct).toEqual({
      internalCode: 'F-1', name: 'Cola', categoryId: 2, subcategoryId: null, salePrice: 1500, barcode: null,
    });
  });
});
