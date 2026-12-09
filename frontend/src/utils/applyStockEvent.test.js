import { describe, expect, it } from 'vitest';
import applyStockEvent from './applyStockEvent';

const catalog = [
  { id: 1, itemType: 'PRODUCT', quantityAvailable: 5 },
  { id: 1, itemType: 'SERVICE' },
  { id: 2, itemType: 'PRODUCT', quantityAvailable: 3 },
];

describe('applyStockEvent', () => {
  it('changes only the matching product, never a service with the same id', () => {
    const next = applyStockEvent(catalog, { productId: 1, quantityAvailable: 2 });
    expect(next[0].quantityAvailable).toBe(2);
    expect(next[1]).toBe(catalog[1]);
    expect(next[2]).toBe(catalog[2]);
    expect(catalog[0].quantityAvailable).toBe(5);
  });

  it('returns the same array when nothing changes', () => {
    expect(applyStockEvent(catalog, { productId: 2, quantityAvailable: 3 })).toBe(catalog);
    expect(applyStockEvent(catalog, { productId: 99, quantityAvailable: 1 })).toBe(catalog);
  });
});
