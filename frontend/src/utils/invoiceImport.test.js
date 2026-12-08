import { describe, it, expect } from 'vitest';
import {
  buildRows, applyMatch, suggestedInvoiceDiscount, reviewProblem, buildCommand, productForRow,
  clearSuggestions, NEW_SUPPLIER, detectPackSize, packOptions, costsRequest, salePriceOf, priceProblem, gainOf,
} from './invoiceImport';

const draftLine = (extra = {}) => ({
  description: 'GASEOSA COLA', quantity: 2, unitPrice: 10000, lineTotal: 20000, taxRate: 19, discount: null, ...extra,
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

describe('detectPackSize', () => {
  it.each([
    ['CHOCOLATINA JET X 50 UND NUTRESA', 50],
    ['SUPER COCO TURRON X 100 UND', 100],
    ['ALQUERIA AVENA PRO CUBANA DISPLEY X8UND', 8],
    ['CHICHARRON/28G/12UND EMANUEL', 12],
    ['MANI/MOTO/CJA/12UND', 12],
    ['GALLETA TOSH MIEL X 9 UND NUTRESA', 9],
    ['GASEOSA COLA 400 X12', 12],
    ['Chocolatina x100', 100],
  ])('finds the package size in %s', (description, size) => {
    expect(detectPackSize(description)).toBe(size);
  });

  it.each([
    'POPETAS FAMILIAR 165GR M&M',
    'ROSQUITAS YUQUILLAS X 35GR',
    'GASEOSA X 400 ML',
    'ACEITE X 1.5L',
    'ARROZ X 5 KG',
    'AGUA X1',
    'HUEVO UNIDAD',
    '',
  ])('does not take a weight, a volume or a single unit as a package: %s', (description) => {
    expect(detectPackSize(description)).toBeNull();
  });
});

describe('choosing how a package enters the stock', () => {
  const chocolatina = (extra = {}) => draftLine({
    description: 'CHOCOLATINA JET X 50 UND', quantity: 1, unitPrice: 41000, lineTotal: 41000, ...extra,
  });
  const row = (extra = {}) => ({ ...buildRows({ lines: [chocolatina()] })[0], mode: 'existing', productId: 5, ...extra });
  const suggestion = (extra) => ({ lines: [{ productId: 5, unitsPerPackage: 1, candidates: [], ...extra }] });

  it('is left to the person: nothing is multiplied and the review cannot be confirmed', () => {
    expect(row()).toMatchObject({ packSize: 50, unitsPerPackage: '' });
    expect(reviewProblem(header, [row()])).toMatch(/Línea 1.*empaque/);
    expect(reviewProblem(header, [row({ unitsPerPackage: '50' })])).toBeNull();
    expect(reviewProblem(header, [row({ unitsPerPackage: '1' })])).toBeNull();
  });

  it('offers both readings with the units and the value of each one', () => {
    expect(packOptions(row())).toEqual([
      { units: 1, totalUnits: 1, unitValue: 41000 },
      { units: 50, totalUnits: 50, unitValue: 820 },
    ]);
    expect(packOptions(row({ quantity: '2', amount: '82000', discount: '2000' }))[1])
      .toEqual({ units: 50, totalUnits: 100, unitValue: 800 });
    expect(packOptions(row({ quantity: '', amount: '' }))[1])
      .toEqual({ units: 50, totalUnits: null, unitValue: null });
    expect(packOptions(buildRows({ lines: [draftLine({ description: 'PANELA' })] })[0])).toEqual([]);
  });

  it('uses what was remembered for the supplier', () => {
    const [remembered] = applyMatch(buildRows({ lines: [chocolatina()] }),
      suggestion({ source: 'REMEMBERED', unitsPerPackage: 50 }));
    expect(remembered.unitsPerPackage).toBe('50');
  });

  it('is not decided by a product that only has the same name', () => {
    const [named] = applyMatch(buildRows({ lines: [chocolatina()] }), suggestion({ source: 'EXACT_NAME' }));
    expect(named).toMatchObject({ productId: 5, unitsPerPackage: '' });
  });

  it('keeps the choice when suggestions arrive later, and still suggests the product', () => {
    const chosen = { ...buildRows({ lines: [chocolatina()] })[0], unitsPerPackage: '50', unitsChosen: true };
    const [result] = applyMatch([chosen], suggestion({ source: 'EXACT_NAME' }));
    expect(result).toMatchObject({ productId: 5, unitsPerPackage: '50' });
    expect(clearSuggestions([result])[0]).toMatchObject({ productId: null, unitsPerPackage: '50' });
  });

  it('forgets a remembered choice when the supplier changes', () => {
    const [remembered] = applyMatch(buildRows({ lines: [chocolatina()] }),
      suggestion({ source: 'REMEMBERED', unitsPerPackage: 50 }));
    expect(clearSuggestions([remembered])[0].unitsPerPackage).toBe('');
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

describe('sale prices during the review', () => {
  const product = { id: 5, salePrice: 1500 };
  const productOf = () => product;
  const newRow = (salePrice) => ready({
    mode: 'new', productId: null,
    newProduct: { internalCode: 'F-1', name: 'Cola', categoryId: '2', salePrice, barcode: '' },
  });

  it('starts empty: the person types every price', () => {
    const [row] = buildRows({ lines: [draftLine()] });
    expect(row.newSalePrice).toBe('');
    expect(row.newProduct.salePrice).toBe('');
  });

  it('keeps the current price of an existing product unless another one is typed', () => {
    expect(salePriceOf(ready(), [ready()], product)).toBe(1500);
    expect(salePriceOf(ready({ newSalePrice: '3000' }), [], product)).toBe(3000);
    expect(salePriceOf(newRow(''), [], null)).toBeNull();
    expect(salePriceOf(newRow('900'), [], null)).toBe(900);
  });

  it('applies a typed price to every line of the same product', () => {
    const rows = [ready({ newSalePrice: '3000' }), ready()];
    expect(salePriceOf(rows[1], rows, product)).toBe(3000);
  });

  it('does not borrow the price of an excluded or different product', () => {
    const rows = [ready({ newSalePrice: '3000', excluded: true }), ready({ productId: 6, newSalePrice: '4000' }), ready()];
    expect(salePriceOf(rows[2], rows, product)).toBe(1500);
  });

  it('blocks a price below the cost and names the line', () => {
    expect(priceProblem([ready()], [2380], productOf)).toMatch(/Línea 1.*por debajo del costo/);
    expect(priceProblem([ready({ newSalePrice: '3000' })], [2380], productOf)).toBeNull();
    expect(priceProblem([newRow('900')], [1000], () => null)).toMatch(/Línea 1.*por debajo del costo/);
    expect(priceProblem([newRow('1000')], [1000], () => null)).toBeNull();
  });

  it('does not judge a cost that is not known yet, nor an excluded line', () => {
    expect(priceProblem([ready()], null, productOf)).toBeNull();
    expect(priceProblem([ready()], [null], productOf)).toBeNull();
    expect(priceProblem([ready({ excluded: true })], [9999], productOf)).toBeNull();
  });

  it('refuses two different prices for the same product', () => {
    const rows = [ready({ newSalePrice: '3000' }), ready({ newSalePrice: '3500' })];
    expect(priceProblem(rows, [10, 10], productOf)).toMatch(/Línea 2.*dos precios/);
  });

  it('refuses a negative new price', () => {
    expect(reviewProblem(header, [ready({ newSalePrice: '-1' })])).toMatch(/Línea 1.*precio de venta/);
  });

  it('sends the new price only for an existing product that is received', () => {
    const command = buildCommand('token', header, [
      ready({ newSalePrice: '3000' }),
      ready(),
      ready({ newSalePrice: '3000', excluded: true }),
      { ...newRow('1500'), newSalePrice: '3000' },
    ]);
    expect(command.items.map((item) => item.newSalePrice)).toEqual([3000, null, null, null]);
  });

  it('forgets a typed price when the suggested product changes', () => {
    const rows = [ready({ newSalePrice: '3000' })];
    const match = (productId) => ({ lines: [{ productId, unitsPerPackage: 1, candidates: [] }] });
    expect(applyMatch(rows, match(6))[0].newSalePrice).toBe('');
    expect(applyMatch(rows, match(5))[0].newSalePrice).toBe('3000');
  });

  it('asks for costs with only what the calculation needs', () => {
    const request = costsRequest({ ...header, invoiceDiscount: '100' }, [newRow(''), ready({ excluded: true })]);
    expect(request).toMatchObject({ amountsIncludeTax: false, invoiceDiscount: 100 });
    expect(request.items).toEqual([
      { excluded: false, quantity: 2, unitsPerPackage: 1, amount: 20000, discount: null, taxRate: 19 },
      { excluded: true, quantity: null, unitsPerPackage: null, amount: 20000, discount: null, taxRate: 19 },
    ]);
  });

  it('shows the gain over the cost', () => {
    expect(gainOf(2600, 2000)).toEqual({ value: 600, percent: 30 });
    expect(gainOf(1800, 2000)).toEqual({ value: -200, percent: -10 });
    expect(gainOf(500, 0)).toEqual({ value: 500, percent: null });
    expect(gainOf(null, 2000)).toBeNull();
    expect(gainOf(2000, null)).toBeNull();
  });
});
