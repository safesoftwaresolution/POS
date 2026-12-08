import { describe, expect, it } from 'vitest';
import { stockShortages } from './stockCheck';

const product = (id, quantityAvailable) => ({ id, itemType: 'PRODUCT', quantityAvailable });
const line = (id, quantity) => ({ id, itemType: 'PRODUCT', quantity });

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
});
