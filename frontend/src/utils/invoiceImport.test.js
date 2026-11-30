import { describe, it, expect } from 'vitest';
import {
  buildRows, applyMatch, suggestedInvoiceDiscount, reviewProblem, buildCommand,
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

  it('does not subtract a line discount twice', () => {
    const gross = buildRows({ lines: [draftLine({ discount: 1000 })] })[0];
    const alreadyNet = buildRows({ lines: [draftLine({ discount: 1000, lineTotal: 19000 })] })[0];
    expect(gross.discount).toBe('1000');
    expect(alreadyNet.discount).toBe('');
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
  it('suggests a header discount only when the lines are still gross', () => {
    const lines = [draftLine()];
    expect(suggestedInvoiceDiscount({ discount: 500, subtotal: 20000, lines })).toBe('500');
    expect(suggestedInvoiceDiscount({ discount: 500, subtotal: 19500, lines })).toBe('');
    expect(suggestedInvoiceDiscount({ discount: 500, subtotal: null, lines })).toBe('');
    expect(suggestedInvoiceDiscount({ discount: 500, subtotal: 20000, lines: [draftLine({ discount: 500 })] })).toBe('');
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

  it('needs at least one line to receive', () => {
    expect(reviewProblem(header, [ready({ excluded: true })])).toMatch(/inventario/);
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
