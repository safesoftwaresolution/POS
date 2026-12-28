import { describe, expect, it } from 'vitest';
import {
  EMPTY_PRESENTATION, canSavePresentation, minPresentationPrice, presentationCommand, presentationProblem,
} from './presentations';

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

  it('dice qué falta en vez de solo deshabilitar el botón', () => {
    expect(presentationProblem(box, 1000)).toBeNull();
    expect(presentationProblem({ ...box, name: '  ' })).toBe('Escribe el nombre del paquete, por ejemplo "Caja x12".');
    expect(presentationProblem({ ...box, unitsPerPresentation: '' })).toBe('Indica cuántas unidades trae el paquete.');
    expect(presentationProblem({ ...box, unitsPerPresentation: '1' }))
      .toBe('Un paquete trae 2 unidades o más: 1 unidad ya es el producto.');
    expect(presentationProblem({ ...box, salePrice: '0' })).toBe('Indica el precio de venta del paquete.');
    expect(presentationProblem(null)).toBe('Escribe el nombre del paquete, por ejemplo "Caja x12".');
  });

  it('no deja guardar un paquete más barato que el costo de sus unidades, igual que el servidor', () => {
    expect(presentationProblem(box, 2000)).toBe('El precio no puede ser menor que el costo de 24 unidades ($48.000).');
    expect(canSavePresentation(box, 2000)).toBe(false);
    expect(canSavePresentation(box, 1250)).toBe(true);
    // without a known cost there is no floor to check
    expect(canSavePresentation(box, 0)).toBe(true);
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
