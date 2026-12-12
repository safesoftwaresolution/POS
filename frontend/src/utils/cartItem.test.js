import { describe, expect, it } from 'vitest';
import { cartKey, isCombo, isService, toSaleLine } from './cartItem';

describe('cartItem', () => {
  it('distingue un producto y un servicio con el mismo id', () => {
    expect(cartKey({ id: 3 })).toBe('PRODUCT-3');
    expect(cartKey({ id: 3, itemType: 'PRODUCT' })).toBe('PRODUCT-3');
    expect(cartKey({ id: 3, itemType: 'SERVICE' })).toBe('SERVICE-3');
  });

  it('isService solo es verdadero para servicios', () => {
    expect(isService({ itemType: 'SERVICE' })).toBe(true);
    expect(isService({ itemType: 'PRODUCT' })).toBe(false);
    expect(isService(undefined)).toBe(false);
  });

  it('envía productId o serviceId, nunca ambos', () => {
    expect(toSaleLine({ id: 7, quantity: 2, price: 1000 }))
      .toEqual({ productId: 7, presentationId: null, serviceId: null, quantity: 2, unitPrice: 1000 });
    expect(toSaleLine({ id: 9, itemType: 'SERVICE', quantity: 1, price: 119000 }))
      .toEqual({ productId: null, presentationId: null, serviceId: 9, quantity: 1, unitPrice: 119000 });
  });

  it('envía la presentación vendida junto al producto', () => {
    expect(toSaleLine({ id: 7, presentationId: 3, quantity: 2, price: 50000 }))
      .toEqual({ productId: 7, presentationId: 3, serviceId: null, quantity: 2, unitPrice: 50000 });
  });
});

describe('cartItem combos', () => {
  it('un combo es otra clase de línea: su id no choca con el de un producto', () => {
    expect(cartKey({ id: 3, itemType: 'COMBO' })).toBe('COMBO-3');
    expect(isCombo({ itemType: 'COMBO' })).toBe(true);
    expect(isCombo({ itemType: 'PRODUCT' })).toBe(false);
    expect(isService({ itemType: 'COMBO' })).toBe(false);
  });

  it('envía solo el comboId de un combo, sin producto ni presentación', () => {
    expect(toSaleLine({ id: 4, itemType: 'COMBO', presentationId: 7, quantity: 2, price: 10000 }))
      .toEqual({ productId: null, presentationId: null, serviceId: null, comboId: 4, quantity: 2, unitPrice: 10000 });
  });
});

describe('cartItem without combos', () => {
  // Probe from the independent verification: adding combos left the other lines byte-identical (same keys, same order).
  it('las líneas de producto, paquete y servicio viajan igual que antes de los combos', () => {
    expect(JSON.stringify(toSaleLine({ id: 5, itemType: 'PRODUCT', quantity: 1, price: 10 })))
      .toBe('{"productId":5,"presentationId":null,"serviceId":null,"quantity":1,"unitPrice":10}');
    expect(JSON.stringify(toSaleLine({ id: 5, itemType: 'PRODUCT', presentationId: 3, quantity: 1, price: 10 })))
      .toBe('{"productId":5,"presentationId":3,"serviceId":null,"quantity":1,"unitPrice":10}');
    expect(JSON.stringify(toSaleLine({ id: 2, itemType: 'SERVICE', quantity: 1, price: 10 })))
      .toBe('{"productId":null,"presentationId":null,"serviceId":2,"quantity":1,"unitPrice":10}');
  });
});
