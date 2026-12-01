import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import InvoiceImportModal from './InvoiceImportModal';
import {
  readInvoiceApi, matchInvoiceApi, confirmInvoiceApi, previewInvoiceCostsApi,
} from '../../../services/purchaseImportsApi';

vi.mock('../../../services/purchaseImportsApi', () => ({
  readInvoiceApi: vi.fn(), matchInvoiceApi: vi.fn(), confirmInvoiceApi: vi.fn(),
  savePurchaseImportSettingsApi: vi.fn(), previewInvoiceCostsApi: vi.fn(),
}));
vi.mock('../../../services/categoriesApi', () => ({ getCategoriesApi: vi.fn(async () => [{ id: 2, name: 'Bebidas' }]) }));
vi.mock('../../../services/productsApi', () => ({ getProductApi: vi.fn(), getProductsApi: vi.fn(async () => []) }));
vi.mock('../../../utils/image', () => ({ prepareInvoicePhoto: vi.fn(async (file) => file) }));

const product = {
  id: 5, name: 'Arroz', internalCode: 'A-1', purchasePrice: 800, salePrice: 1500, quantityAvailable: 3, active: true,
};
const line = (description, extra = {}) => ({
  description, quantity: 10, unit: 'UND', unitPrice: null, lineTotal: 10000, taxRate: 19, discount: null, ...extra,
});

beforeEach(() => {
  vi.clearAllMocks();
  readInvoiceApi.mockResolvedValue({
    supplierName: 'Central', supplierTaxId: '900', invoiceNumber: 'FE-1', pricesIncludeTax: true, total: 30000,
    discount: null, tax: null, lines: [line('Arroz'), line('Cola'), line('Panela')],
    alerts: [{ line: 2, field: 'lineTotal', message: 'El valor no cuadra' }], photoHashes: ['x'], readingToken: 'token',
  });
  const match = (productId) => ({ productId, source: productId ? 'EXACT_NAME' : null, unitsPerPackage: 1, candidates: [] });
  matchInvoiceApi.mockResolvedValue({ supplierId: 3, duplicatePurchaseId: null, lines: [match(5), match(null), match(5)] });
  previewInvoiceCostsApi.mockResolvedValue({ costIncludesTax: true, unitCosts: [1000, 1000, 1000], total: 30000 });
  confirmInvoiceApi.mockResolvedValue({ id: 1 });
});
afterEach(cleanup);

const button = (name) => screen.getByRole('button', { name });

async function readInvoice() {
  render(<InvoiceImportModal
    suppliers={[{ id: 3, companyName: 'Central' }]}
    products={[product]}
    costIncludesTax
    onCostRuleChange={vi.fn()}
    onClose={vi.fn()}
    onDone={vi.fn()}
  />);
  fireEvent.change(screen.getByLabelText('Fotos de la factura'), {
    target: { files: [new File(['a'], 'f.jpg', { type: 'image/jpeg' })] },
  });
  await screen.findByText('Foto 1');
  fireEvent.click(button('Leer factura'));
  await screen.findByText('1 de 3 líneas listas');
}

it('shows only the doubtful lines open and does not move on while any is pending', async () => {
  await readInvoice();

  expect(button('Editar línea 1')).toBeTruthy();
  expect(screen.queryByRole('button', { name: 'Editar línea 2' })).toBeNull();
  expect(screen.getByText('El valor no cuadra')).toBeTruthy();
  expect(button('Continuar a precios').disabled).toBe(true);
  expect(screen.queryByLabelText(/Costo que guarda tu tienda/)).toBeNull();

  fireEvent.click(screen.getByLabelText('Ver solo las pendientes'));
  expect(screen.queryByRole('button', { name: 'Editar línea 1' })).toBeNull();
});

it('walks through the lines and the prices and confirms what was typed', async () => {
  await readInvoice();

  fireEvent.click(button('Marcar línea 3 como revisada'));
  await screen.findByText('2 de 3 líneas listas');

  fireEvent.click(button('Crear producto nuevo'));
  await screen.findByRole('option', { name: 'Bebidas' });
  fireEvent.change(screen.getByLabelText('Categoría'), { target: { value: '2' } });
  fireEvent.click(button('Marcar línea 2 como revisada'));
  await screen.findByText('3 de 3 líneas listas');

  fireEvent.click(button('Continuar a precios'));
  expect(screen.getByText('1 producto nuevo sin precio')).toBeTruthy();
  expect(screen.getByLabelText(/Costo que guarda tu tienda/)).toBeTruthy();
  expect(button('Confirmar e ingresar al inventario').disabled).toBe(true);

  fireEvent.change(screen.getByLabelText('Precio de venta de Cola, línea 2'), { target: { value: '1600' } });
  await screen.findByText('Total que se registrará: $30.000');
  expect(screen.getByText('Total en la factura: $30.000')).toBeTruthy();
  fireEvent.click(button('Confirmar e ingresar al inventario'));

  await waitFor(() => expect(confirmInvoiceApi).toHaveBeenCalledTimes(1));
  const [command] = confirmInvoiceApi.mock.calls[0];
  expect(command.items[1].newProduct).toMatchObject({ name: 'Cola', categoryId: 2, salePrice: 1600 });
  expect(command.items[0].newSalePrice).toBeNull();
});

it('shows a confirmation error next to the buttons', async () => {
  confirmInvoiceApi.mockRejectedValue(new Error('La regla de costo cambió'));
  await readInvoice();
  fireEvent.click(button('Marcar línea 3 como revisada'));
  fireEvent.click(screen.getByRole('checkbox', { name: 'No ingresar' }));
  await screen.findByText('3 de 3 líneas listas');
  fireEvent.click(button('Continuar a precios'));
  await waitFor(() => expect(button('Confirmar e ingresar al inventario').disabled).toBe(false));

  fireEvent.click(button('Confirmar e ingresar al inventario'));

  const alert = await screen.findByRole('alert');
  expect(alert.textContent).toBe('La regla de costo cambió');
  expect(alert.parentElement.contains(button('Confirmar e ingresar al inventario'))).toBe(true);
});

it('goes back to the lines without losing the typed prices', async () => {
  await readInvoice();
  fireEvent.click(button('Marcar línea 3 como revisada'));
  const exclude = screen.getByRole('checkbox', { name: 'No ingresar' });
  fireEvent.click(exclude);
  await screen.findByText('3 de 3 líneas listas');
  fireEvent.click(button('Continuar a precios'));
  fireEvent.change(screen.getByLabelText('Precio de venta de Arroz, línea 1'), { target: { value: '1700' } });

  fireEvent.click(button('Volver a las líneas'));
  fireEvent.click(button('Continuar a precios'));

  expect(screen.getByLabelText('Precio de venta de Arroz, línea 1').value).toBe('1700');
});
