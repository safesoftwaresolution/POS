import { describe, expect, it } from 'vitest';
import { ITEM_PRODUCT, ITEM_SERVICE } from './cartItem';
import { catalogEntries } from './posCatalog';

const box = { id: 7, name: 'Caja x12', unitsPerPresentation: 12, salePrice: 30000, barcode: null };
const pack = { id: 8, name: 'Six pack', unitsPerPresentation: 6, salePrice: 16000, barcode: 'SIX-1' };
const soda = {
  id: 1, itemType: ITEM_PRODUCT, name: 'Gaseosa', barcode: '770001', internalCode: 'GAS-1', categoryName: 'Bebidas',
  presentations: [pack, box],
};
const bread = { id: 2, itemType: ITEM_PRODUCT, name: 'Pan', barcode: '770002', internalCode: 'PAN-1', categoryName: 'Panadería' };
const haircut = { id: 1, itemType: ITEM_SERVICE, name: 'Corte', code: 'SRV-1', categoryName: 'Servicios' };

const shape = (entries) => entries.map((e) => [e.item.name, e.presentation?.name ?? null]);

describe('catalogEntries', () => {
  it('lists every presentation as its own item right after its product', () => {
    expect(shape(catalogEntries([soda, bread, haircut]))).toEqual([
      ['Gaseosa', null],
      ['Gaseosa', 'Six pack'],
      ['Gaseosa', 'Caja x12'],
      ['Pan', null],
      ['Corte', null],
    ]);
  });

  it('keeps the presentation linked to its product, with the same key the cart line gets', () => {
    const [base, six] = catalogEntries([soda]);
    expect(base.key).toBe('PRODUCT-1');
    expect(six.item).toBe(soda);
    expect(six.presentation).toBe(pack);
    expect(six.key).toBe('PRODUCT-1-P8');
  });

  it('finds a presentation by its own name even when the product name does not match', () => {
    expect(shape(catalogEntries([soda, bread], { query: 'caja' }))).toEqual([['Gaseosa', 'Caja x12']]);
  });

  it('finds a presentation by its own barcode', () => {
    expect(shape(catalogEntries([soda], { query: 'SIX-1' }))).toEqual([['Gaseosa', 'Six pack']]);
  });

  it('shows the product and all its presentations when the product matches', () => {
    expect(shape(catalogEntries([soda, bread], { query: 'gas' }))).toEqual([
      ['Gaseosa', null],
      ['Gaseosa', 'Six pack'],
      ['Gaseosa', 'Caja x12'],
    ]);
    expect(shape(catalogEntries([soda, bread], { query: '770002' }))).toEqual([['Pan', null]]);
    expect(shape(catalogEntries([soda, haircut], { query: 'srv-1' }))).toEqual([['Corte', null]]);
  });

  it('applies the category to the presentations too', () => {
    expect(shape(catalogEntries([soda, bread], { category: 'Panadería' }))).toEqual([['Pan', null]]);
    expect(catalogEntries([soda, bread], { category: 'Bebidas' })).toHaveLength(3);
  });
});
