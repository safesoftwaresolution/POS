import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import MinStockModal from './MinStockModal';
import { updateMinStockApi } from '../../services/productsApi';

vi.mock('../../services/productsApi', () => ({ updateMinStockApi: vi.fn() }));

const product = { id: 7, name: 'Arroz 500g', quantityAvailable: 12, minStock: 5 };

beforeEach(() => vi.clearAllMocks());
afterEach(cleanup);

const input = () => screen.getByLabelText(/Unidades mínimas/);
const save = () => screen.getByRole('button', { name: 'Guardar' });

it('starts with the current minimum and saves the new one as a number', async () => {
  const updated = { ...product, minStock: 20 };
  updateMinStockApi.mockResolvedValue(updated);
  const onClose = vi.fn();
  const onDone = vi.fn();
  render(<MinStockModal product={product} onClose={onClose} onDone={onDone} />);

  expect(input().value).toBe('5');
  fireEvent.change(input(), { target: { value: '20' } });
  fireEvent.click(save());

  await waitFor(() => expect(onClose).toHaveBeenCalled());
  expect(updateMinStockApi).toHaveBeenCalledWith(7, 20);
  expect(onDone).toHaveBeenCalledWith(updated);
});

it('accepts zero', async () => {
  updateMinStockApi.mockResolvedValue({ ...product, minStock: 0 });
  render(<MinStockModal product={product} onClose={vi.fn()} />);

  fireEvent.change(input(), { target: { value: '0' } });
  fireEvent.click(save());

  await waitFor(() => expect(updateMinStockApi).toHaveBeenCalledWith(7, 0));
});

it('does not send a negative or decimal minimum', () => {
  render(<MinStockModal product={product} onClose={vi.fn()} />);

  fireEvent.change(input(), { target: { value: '-3' } });
  expect(screen.getByText('Escribe un número entero de 0 o más.')).toBeTruthy();
  expect(save().disabled).toBe(true);

  fireEvent.change(input(), { target: { value: '2.5' } });
  expect(save().disabled).toBe(true);

  fireEvent.change(input(), { target: { value: '' } });
  expect(save().disabled).toBe(true);
  expect(updateMinStockApi).not.toHaveBeenCalled();
});

it('shows the server error and stays open', async () => {
  updateMinStockApi.mockRejectedValue(new Error('Producto no encontrado con ID: 7'));
  const onClose = vi.fn();
  render(<MinStockModal product={product} onClose={onClose} />);

  fireEvent.click(save());

  expect(await screen.findByText('Producto no encontrado con ID: 7')).toBeTruthy();
  expect(onClose).not.toHaveBeenCalled();
});
