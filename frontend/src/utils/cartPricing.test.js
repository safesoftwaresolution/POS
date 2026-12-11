import { describe, expect, it } from 'vitest';
import { repriceCart, ticketTotal } from './cartPricing';

const line = { id: 1, itemType: 'PRODUCT', price: 1000, quantity: 2 };

describe('repriceCart', () => {
  it('takes the live price and remembers the previous one', () => {
    expect(repriceCart([line], [{ id: 1, itemType: 'PRODUCT', salePrice: 1200 }])[0])
      .toMatchObject({ price: 1200, previousPrice: 1000 });
  });

  it('prices a pack from its presentation', () => {
    const pack = { ...line, presentationId: 7, price: 9000 };
    const product = { id: 1, itemType: 'PRODUCT', salePrice: 1000, presentations: [{ id: 7, salePrice: 9500 }] };
    expect(repriceCart([pack], [product])[0].price).toBe(9500);
  });

  it('keeps the line when the price is the same or the item is not in the catalog', () => {
    expect(repriceCart([line], [{ id: 1, itemType: 'PRODUCT', salePrice: 1000 }])[0]).toBe(line);
    expect(repriceCart([line], [])[0]).toBe(line);
  });
});

describe('ticketTotal', () => {
  it('adds decimals without floating point residue', () => {
    expect(ticketTotal([{ price: 0.1, quantity: 1 }, { price: 0.2, quantity: 1 }])).toBe(0.3);
  });
});
