import { describe, expect, it } from 'vitest';
import { EMPTY_PRESENTATION, canSavePresentation, minPresentationPrice, presentationCommand } from './presentations';

const box = { name: ' Caja x24 ', unitsPerPresentation: '24', salePrice: '30000', barcode: ' CJ-1 ' };

describe('presentations', () => {
  it('pide nombre, al menos 2 unidades y precio', () => {
    expect(canSavePresentation(box)).toBe(true);
    expect(canSavePresentation(EMPTY_PRESENTATION)).toBe(false);
    expect(canSavePresentation({ ...box, name: '  ' })).toBe(false);
    expect(canSavePresentation({ ...box, unitsPerPresentation: '1' })).toBe(false);
    expect(canSavePresentation({ ...box, salePrice: '' })).toBe(false);
    expect(canSavePresentation(null)).toBe(false);
  });

  it('el precio mínimo es el costo de sus unidades', () => {
    expect(minPresentationPrice(1000, '24')).toBe(24000);
    expect(minPresentationPrice(null, '24')).toBe(0);
    expect(minPresentationPrice(1000, '')).toBe(0);
  });

  it('arma el cuerpo que espera la API, sin espacios y sin código vacío', () => {
    expect(presentationCommand(box)).toEqual({
      name: 'Caja x24', unitsPerPresentation: 24, salePrice: 30000, barcode: 'CJ-1', unitMeasureCode: null,
    });
    expect(presentationCommand({ ...box, barcode: '  ' }).barcode).toBeNull();
  });
});
