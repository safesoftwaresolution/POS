import { describe, expect, it } from 'vitest';
import {
  MAX_BROCHURE_BYTES, MAX_BROCHURE_FILES, brochureFileProblem, brochurePageUrl, formatFileSize, isImageType, moveId,
} from './brochure';

describe('moveId', () => {
  it('sube y baja un archivo', () => {
    expect(moveId([1, 2, 3], 1, -1)).toEqual([2, 1, 3]);
    expect(moveId([1, 2, 3], 1, 1)).toEqual([1, 3, 2]);
  });

  it('no mueve más allá de los extremos y no modifica el arreglo original', () => {
    const ids = [1, 2, 3];
    expect(moveId(ids, 0, -1)).toBe(ids);
    expect(moveId(ids, 2, 1)).toBe(ids);
    moveId(ids, 0, 1);
    expect(ids).toEqual([1, 2, 3]);
  });
});

describe('brochurePageUrl', () => {
  it('arma la dirección pública con el código', () => {
    expect(brochurePageUrl('https://app.test', 'abc123')).toBe('https://app.test/catalogo/abc123');
  });
});

describe('formatFileSize', () => {
  it('muestra el tamaño en la unidad que corresponde', () => {
    expect(formatFileSize(512)).toBe('512 B');
    expect(formatFileSize(2048)).toBe('2 KB');
    expect(formatFileSize(3 * 1024 * 1024)).toBe('3.0 MB');
    expect(formatFileSize(undefined)).toBe('');
  });
});

describe('isImageType', () => {
  it('distingue imágenes de PDF', () => {
    expect(isImageType('image/png')).toBe(true);
    expect(isImageType('application/pdf')).toBe(false);
    expect(isImageType(null)).toBe(false);
  });
});

describe('brochureFileProblem', () => {
  const pdf = { size: 1000, type: 'application/pdf' };

  it('acepta un PDF o una imagen dentro del tope', () => {
    expect(brochureFileProblem(pdf, 0)).toBeNull();
    expect(brochureFileProblem({ size: 1000, type: 'image/webp' }, 3)).toBeNull();
  });

  it('rechaza lo que el backend rechazaría', () => {
    expect(brochureFileProblem(pdf, MAX_BROCHURE_FILES)).toMatch(/hasta 10/);
    expect(brochureFileProblem({ size: MAX_BROCHURE_BYTES + 1, type: 'application/pdf' }, 0)).toMatch(/10 MB/);
    expect(brochureFileProblem({ size: 10, type: 'image/svg+xml' }, 0)).toMatch(/PDF o imágenes/);
  });
});
