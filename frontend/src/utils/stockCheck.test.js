import { describe, expect, it } from 'vitest';
import { describeStock, stockShortages, unitsInCart } from './stockCheck';
import { cartKey, presentationLine } from './cartItem';

const product = (id, quantityAvailable) => ({ id, itemType: 'PRODUCT', quantityAvailable });
const line = (id, quantity) => ({ id, itemType: 'PRODUCT', quantity });
const pack = (id, quantity, units = 20, presentationId = 7) => ({ id, itemType: 'PRODUCT', quantity, presentationId, unitsPerPresentation: units });

describe('stockShortages', () => {
  it('is empty when every line fits the live stock', () => {
    expect(stockShortages([line(1, 2)], [product(1, 2)])).toEqual({});
  });

  it('flags a line when another sale lowered the stock below the cart quantity', () => {
    expect(stockShortages([line(1, 3)], [product(1, 1)])).toEqual({ 'PRODUCT-1': { available: 1, requested: 3 } });
  });

  it('treats a product that left the catalog as out of stock', () => {
    expect(stockShortages([line(9, 1)], [product(1, 5)])).toEqual({ 'PRODUCT-9': { available: 0, requested: 1 } });
  });

  it('never flags services', () => {
    const service = { id: 1, itemType: 'SERVICE', quantity: 50 };
    expect(stockShortages([service], [{ id: 1, itemType: 'SERVICE' }])).toEqual({});
  });

  it('counts a pack by its units, against the same stock as the loose units', () => {
    // 2 packs of 20 = 40 units fit in 45; adding 6 loose (46) does not, and BOTH lines are flagged
    expect(stockShortages([pack(1, 2)], [product(1, 45)])).toEqual({});
    const result = stockShortages([pack(1, 2), line(1, 6)], [product(1, 45)]);
    expect(result).toEqual({
      'PRODUCT-1-P7': { available: 45, requested: 46 },
      'PRODUCT-1': { available: 45, requested: 46 },
    });
  });
});

describe('unitsInCart', () => {
  it('sums loose units and packs of one product only', () => {
    expect(unitsInCart([line(1, 5), pack(1, 2), line(2, 9)], 'PRODUCT-1')).toBe(45);
  });
});

describe('describeStock', () => {
  const presentations = [{ id: 7, name: 'Paquete x20', unitsPerPresentation: 20 }];

  it('reads the stock in packs and loose units', () => {
    expect(describeStock(55, presentations)).toEqual({ packs: 2, loose: 15, name: 'Paquete x20' });
  });

  it('is null without presentations or when the stock does not fill a pack', () => {
    expect(describeStock(55, [])).toBeNull();
    expect(describeStock(19, presentations)).toBeNull();
  });
});

describe('cart keys', () => {
  it('keeps a pack and a loose unit of the same product as different lines', () => {
    const base = { id: 1, itemType: 'PRODUCT', name: 'Chicles', salePrice: 3000 };
    const packLine = presentationLine(base, { id: 7, name: 'Paquete x20', unitsPerPresentation: 20, salePrice: 50000 });
    expect(cartKey(base)).toBe('PRODUCT-1');
    expect(cartKey(packLine)).toBe('PRODUCT-1-P7');
    expect(packLine).toMatchObject({ price: 50000, name: 'Chicles — Paquete x20', unitsPerPresentation: 20 });
  });
});
