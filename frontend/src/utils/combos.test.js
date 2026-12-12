import { describe, expect, it } from 'vitest';
import {
  EMPTY_COMBO, MAX_COMPONENTS, addComponent, comboCommand, comboForm, comboProblem, componentLabel, componentPrice, regularPrice,
  applySuggestedPrice, removeComponent, setComponentQuantity, suggestedPrice,
} from './combos';

const coffee = { id: 1, name: 'Café', salePrice: 4000, presentations: [] };
const cookies = {
  id: 2, name: 'Galletas', salePrice: 1000,
  presentations: [{ id: 7, name: 'Six pack', unitsPerPresentation: 6, salePrice: 5500 }],
};
const catalog = [coffee, cookies];

const breakfast = {
  ...EMPTY_COMBO,
  name: ' Combo desayuno ',
  salePrice: '10000',
  taxRate: '19',
  components: [
    { productId: 1, presentationId: null, quantity: '2' },
    { productId: 2, presentationId: 7, quantity: '1' },
  ],
};

describe('combos', () => {
  it('agrega un producto o un paquete, y suma cantidad si ya estaba', () => {
    let form = addComponent(EMPTY_COMBO, coffee);
    form = addComponent(form, cookies, cookies.presentations[0]);
    form = addComponent(form, coffee);

    expect(form.components).toEqual([
      { productId: 1, presentationId: null, quantity: '2' },
      { productId: 2, presentationId: 7, quantity: '1' },
    ]);
    // The loose cookie is another component than its six pack.
    expect(addComponent(form, cookies).components).toHaveLength(3);
  });

  it('cambia la cantidad de un componente y lo quita', () => {
    const form = setComponentQuantity(breakfast, 0, '5');
    expect(form.components[0].quantity).toBe('5');
    expect(removeComponent(form, 0).components).toEqual([{ productId: 2, presentationId: 7, quantity: '1' }]);
  });

  it('precio por separado: cada componente a su precio de hoy, el paquete al suyo', () => {
    expect(componentPrice({ productId: 2, presentationId: 7 }, catalog)).toBe(5500);
    expect(componentPrice({ productId: 1, presentationId: null }, catalog)).toBe(4000);
    expect(componentPrice({ productId: 99, presentationId: null }, catalog)).toBeNull();
    expect(regularPrice(breakfast.components, catalog)).toBe(2 * 4000 + 5500);
  });

  it('valor sugerido: la suma de sus productos y paquetes por su cantidad, en pesos enteros', () => {
    expect(suggestedPrice(breakfast.components, catalog)).toBe(13500);
    expect(suggestedPrice([], catalog)).toBe(0);
    const odd = [{ ...coffee, salePrice: 1000.6 }];
    expect(suggestedPrice([{ productId: 1, presentationId: null, quantity: '1' }], odd)).toBe(1001);
  });

  it('aceptar el valor sugerido llena el valor del combo y no toca lo demás', () => {
    const empty = { ...breakfast, salePrice: '' };
    expect(applySuggestedPrice(empty, catalog)).toEqual({ ...empty, salePrice: '13500' });
    expect(applySuggestedPrice({ ...breakfast, salePrice: '9000' }, catalog).salePrice).toBe('13500');
  });

  it('nombra cada componente, aunque ya no esté en el catálogo activo', () => {
    expect(componentLabel({ productId: 2, presentationId: 7 }, catalog)).toBe('Galletas — Six pack');
    expect(componentLabel({ productId: 1, presentationId: null }, catalog)).toBe('Café');
    const saved = [{ productId: 5, presentationId: 9, productName: 'Té', presentationName: 'Caja x10' }];
    expect(componentLabel({ productId: 5, presentationId: 9 }, catalog, saved)).toBe('Té — Caja x10');
    expect(componentLabel({ productId: 6, presentationId: null }, catalog)).toBe('Producto 6');
  });

  it('dice qué falta, con las mismas reglas del servidor', () => {
    expect(comboProblem(breakfast)).toBeNull();
    expect(comboProblem({ ...breakfast, name: '  ' })).toBe('Escribe el nombre del combo.');
    expect(comboProblem({ ...breakfast, name: 'x'.repeat(101) })).toBe('El nombre del combo admite hasta 100 caracteres.');
    expect(comboProblem({ ...breakfast, salePrice: '0' })).toBe('Indica el valor del combo.');
    expect(comboProblem({ ...breakfast, salePrice: '' })).toBe('Indica el valor del combo.');
    expect(comboProblem({ ...breakfast, components: [] })).toBe('Agrega al menos un producto al combo.');
    // Same order as the form: name, products, then the combo value.
    expect(comboProblem({ ...breakfast, salePrice: '', components: [] })).toBe('Agrega al menos un producto al combo.');
    expect(comboProblem(setComponentQuantity({ ...breakfast, salePrice: '' }, 1, '0')))
      .toBe('Cada producto del combo va de 1 a 1000 unidades.');
    const many = Array.from({ length: MAX_COMPONENTS + 1 }, (_, i) => ({ productId: i + 1, presentationId: null, quantity: '1' }));
    expect(comboProblem({ ...breakfast, components: many })).toBe(`Un combo lleva hasta ${MAX_COMPONENTS} productos.`);
    expect(comboProblem(setComponentQuantity(breakfast, 1, '0'))).toBe('Cada producto del combo va de 1 a 1000 unidades.');
    expect(comboProblem(setComponentQuantity(breakfast, 1, '1001'))).toBe('Cada producto del combo va de 1 a 1000 unidades.');
    expect(comboProblem(setComponentQuantity(breakfast, 1, '1.5'))).toBe('Cada producto del combo va de 1 a 1000 unidades.');
    expect(comboProblem(null)).toBe('Escribe el nombre del combo.');
  });

  it('arma el cuerpo que espera la API; IVA vacío = el más alto de sus productos', () => {
    expect(comboCommand(breakfast)).toEqual({
      name: 'Combo desayuno',
      salePrice: 10000,
      taxRate: 19,
      components: [
        { productId: 1, presentationId: null, quantity: 2 },
        { productId: 2, presentationId: 7, quantity: 1 },
      ],
    });
    expect(comboCommand({ ...breakfast, taxRate: '' }).taxRate).toBeNull();
  });

  it('carga un combo guardado en el formulario', () => {
    const saved = {
      id: 3, name: 'Combo desayuno', salePrice: 10000, taxRate: 0, active: true,
      components: [{ productId: 2, presentationId: 7, quantity: 1, productName: 'Galletas' }],
    };
    expect(comboForm(saved)).toEqual({
      id: 3,
      name: 'Combo desayuno',
      salePrice: '10000',
      taxRate: '0',
      components: [{ productId: 2, presentationId: 7, quantity: '1' }],
    });
  });
});
