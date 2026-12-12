import { describe, expect, it } from 'vitest';
import { comboShortage, combosAvailable, isLowStock, parseMinStock, stockShortages, unitsInCart } from './stockCheck';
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

describe('cart keys', () => {
  it('keeps a pack and a loose unit of the same product as different lines', () => {
    const base = { id: 1, itemType: 'PRODUCT', name: 'Chicles', salePrice: 3000 };
    const packLine = presentationLine(base, { id: 7, name: 'Paquete x20', unitsPerPresentation: 20, salePrice: 50000 });
    expect(cartKey(base)).toBe('PRODUCT-1');
    expect(cartKey(packLine)).toBe('PRODUCT-1-P7');
    expect(packLine).toMatchObject({ price: 50000, name: 'Chicles — Paquete x20', unitsPerPresentation: 20 });
  });
});

describe('isLowStock', () => {
  const item = (quantityAvailable, minStock, itemType = 'PRODUCT') => ({ id: 1, itemType, quantityAvailable, minStock });

  it('is low at or below the product minimum, like the backend report and alert', () => {
    expect(isLowStock(item(10, 10))).toBe(true);
    expect(isLowStock(item(9, 10))).toBe(true);
    expect(isLowStock(item(11, 10))).toBe(false);
  });

  it('takes a minimum of 0 as 0, not as a default of 5', () => {
    expect(isLowStock(item(3, 0))).toBe(false);
    expect(isLowStock(item(0, 0))).toBe(true);
  });

  it('reads the stock from `stock` when `quantityAvailable` is missing, and a missing minimum as 0', () => {
    expect(isLowStock({ id: 1, stock: 4, minStock: 5 })).toBe(true);
    expect(isLowStock({ id: 1, quantityAvailable: 2 })).toBe(false);
  });

  it('never marks a service, which has no stock', () => {
    expect(isLowStock(item(0, 5, 'SERVICE'))).toBe(false);
  });
});

describe('parseMinStock', () => {
  it('keeps any whole number from 0 up, 0 included', () => {
    expect(parseMinStock(0)).toBe(0);
    expect(parseMinStock('0')).toBe(0);
    expect(parseMinStock('12')).toBe(12);
  });

  it('falls back to the default of 5 when the value is empty, invalid or negative', () => {
    expect(parseMinStock('')).toBe(5);
    expect(parseMinStock(null)).toBe(5);
    expect(parseMinStock(undefined)).toBe(5);
    expect(parseMinStock('abc')).toBe(5);
    expect(parseMinStock(-2)).toBe(5);
  });
});

describe('combos and stock', () => {
  // One breakfast combo takes 2 coffees and one six pack of cookies (6 loose units).
  const combo = (id, quantity) => ({
    id, itemType: 'COMBO', name: 'Desayuno', quantity,
    components: [
      { productId: 1, productName: 'Café', quantity: 2, unitsPerPresentation: 1 },
      { productId: 2, productName: 'Galletas', quantity: 1, unitsPerPresentation: 6 },
    ],
  });

  it('cuenta las unidades de cada producto que se lleva un combo', () => {
    const cart = [combo(5, 2), line(1, 1)];
    expect(unitsInCart(cart, 'PRODUCT-1')).toBe(5);
    expect(unitsInCart(cart, 'PRODUCT-2')).toBe(12);
  });

  it('un combo y el producto suelto comparten el stock: se marcan ambas líneas', () => {
    expect(stockShortages([combo(5, 2)], [product(1, 4), product(2, 50)])).toEqual({});
    // 2 combos take 4 coffees; one more loose coffee does not fit in 4. The combo line says how many combos still fit.
    expect(stockShortages([combo(5, 2), line(1, 1)], [product(1, 4), product(2, 50)])).toEqual({
      'COMBO-5': { available: 1, requested: 2 },
      'PRODUCT-1': { available: 4, requested: 5 },
    });
  });

  it('cuántos combos se pueden armar con el stock que queda', () => {
    expect(combosAvailable(combo(5, 1), [product(1, 9), product(2, 13)])).toBe(2);
    expect(combosAvailable(combo(5, 1), [product(1, 9), product(2, 13)], [line(2, 2)])).toBe(1);
    // A product that left the catalog has no stock.
    expect(combosAvailable(combo(5, 1), [product(1, 9)])).toBe(0);
  });

  it('dice qué producto no alcanza para un combo más', () => {
    expect(comboShortage(combo(5, 1), [product(1, 9), product(2, 13)], [])).toBeNull();
    expect(comboShortage(combo(5, 1), [product(1, 1), product(2, 13)], [])).toEqual({ name: 'Café', left: 1 });
    expect(comboShortage(combo(5, 1), [product(1, 9), product(2, 13)], [combo(5, 2)])).toEqual({ name: 'Galletas', left: 1 });
  });
});
