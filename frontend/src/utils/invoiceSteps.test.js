import { describe, it, expect } from 'vitest';
import { buildRows } from './invoiceImport';
import {
  lineIssue, pendingReason, pendingCount, itemsProblem, pricesProblem, priceSummary, applyCategory,
  uncategorizedNewRows,
} from './invoiceSteps';

const draftLine = { description: 'GASEOSA COLA', quantity: 2, unitPrice: 10000, lineTotal: 20000, taxRate: 19, discount: null };
const ready = (extra = {}) => ({ ...buildRows({ lines: [draftLine] })[0], mode: 'existing', productId: 5, ...extra });
const newRow = (product = {}, extra = {}) => ready({
  mode: 'new', productId: null,
  newProduct: { internalCode: 'F-1', name: 'Cola', categoryId: '2', salePrice: '', barcode: '', ...product },
  ...extra,
});
const header = { supplierId: '3', invoiceNumber: 'FE-1', amountsIncludeTax: false, costIncludesTax: true, invoiceDiscount: '' };
const shown = () => true;
const noAlerts = () => [];
const alert = [{ line: 0, field: 'amount', message: 'No cuadra' }];

describe('what a line is missing before the prices step', () => {
  it('does not ask for sale prices yet', () => {
    expect(lineIssue(header, newRow(), shown)).toBeNull();
    expect(lineIssue(header, ready({ newSalePrice: '-1' }), shown)).toBeNull();
  });

  it('asks for the product, its category and the package choice', () => {
    expect(lineIssue(header, ready({ mode: '', productId: null }), shown)).toMatch(/producto/);
    expect(lineIssue(header, newRow({ categoryId: '' }), shown)).toMatch(/categoría/);
    expect(lineIssue(header, ready({ packSize: 12, unitsPerPackage: '' }), shown)).toMatch(/empaque/);
    expect(lineIssue(header, ready(), () => false)).toMatch(/producto/);
  });

  it('keeps a line with a reading warning pending until the person marks it', () => {
    expect(pendingReason(header, ready(), alert, shown)).toMatch(/aviso/);
    expect(pendingReason(header, ready({ reviewed: true }), alert, shown)).toBeNull();
    expect(pendingReason(header, ready({ reviewed: true, quantity: '2.5' }), alert, shown)).toMatch(/entero/);
  });

  it('never leaves an excluded line pending', () => {
    expect(pendingReason(header, ready({ excluded: true, mode: '' }), alert, shown)).toBeNull();
  });

  it('counts the pending lines', () => {
    const rows = [ready(), ready({ mode: '', productId: null }), ready()];
    expect(pendingCount(header, rows, (index) => (index === 2 ? alert : []), shown)).toBe(2);
  });
});

describe('moving on to the prices', () => {
  it('needs the invoice data, something to receive and no pending lines', () => {
    expect(itemsProblem({ ...header, supplierId: '' }, [ready()], noAlerts, shown)).toMatch(/proveedor/);
    expect(itemsProblem({ ...header, amountsIncludeTax: null }, [ready()], noAlerts, shown)).toMatch(/IVA/);
    expect(itemsProblem(header, [ready({ excluded: true })], noAlerts, shown)).toMatch(/inventario/);
    expect(itemsProblem(header, [ready({ mode: '' }), ready({ mode: '' })], noAlerts, shown)).toMatch(/2 líneas/);
    expect(itemsProblem(header, [ready({ mode: '' })], noAlerts, shown)).toMatch(/1 línea /);
    expect(itemsProblem(header, [ready(), newRow()], noAlerts, shown)).toBeNull();
  });
});

describe('the prices step', () => {
  const productOf = () => ({ id: 5, salePrice: 1500 });

  it('asks for the price of every new product', () => {
    expect(pricesProblem([ready(), newRow()], [10, 10], productOf)).toMatch(/Línea 2.*precio de venta/);
    expect(pricesProblem([ready(), newRow({ salePrice: '20' })], [10, 10], productOf)).toBeNull();
  });

  it('rejects an invalid new price and a price below the cost', () => {
    expect(pricesProblem([ready({ newSalePrice: '-1' })], [10], productOf)).toMatch(/Línea 1.*precio de venta/);
    expect(pricesProblem([ready()], [2000], productOf)).toMatch(/por debajo del costo/);
  });

  it('summarizes what is missing and what loses money', () => {
    const rows = [ready(), newRow(), newRow({ salePrice: '5' }), ready({ excluded: true })];
    expect(priceSummary(rows, [2000, 10, 10, 9999], productOf)).toEqual({ missing: 1, losing: 2 });
  });
});

describe('one category for several new products', () => {
  it('fills only the new products that have none', () => {
    const rows = [newRow({ categoryId: '' }), newRow({ categoryId: '7' }), ready(), newRow({ categoryId: '' }, { excluded: true })];
    expect(uncategorizedNewRows(rows)).toBe(1);
    const result = applyCategory(rows, '4');
    expect(result.map((row) => row.newProduct.categoryId)).toEqual(['4', '7', '', '']);
    expect(result[0].touched).toBe(true);
    expect(result[2]).toBe(rows[2]);
  });
});
