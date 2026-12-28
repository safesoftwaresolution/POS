import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import NewBranchModal from './NewBranchModal';
import { createBranchApi, getBranchDefaultsApi } from '../../services/businessApi';

vi.mock('../../services/businessApi', () => ({ createBranchApi: vi.fn(), getBranchDefaultsApi: vi.fn() }));

const DEFAULTS = {
  name: 'Tienda Padre', email: 'padre@x.co', phone: '300111', address: 'Calle 1', taxId: '900123',
};

beforeEach(() => {
  getBranchDefaultsApi.mockResolvedValue(DEFAULTS);
  createBranchApi.mockResolvedValue({ storeId: 2 });
});
afterEach(() => { cleanup(); vi.clearAllMocks(); });

const open = (billingMode) => render(
  <NewBranchModal business={{ billingMode }} onClose={() => {}} onCreated={() => {}} />,
);
const field = (label) => screen.getByLabelText(label, { exact: false });
const submit = () => fireEvent.click(screen.getByRole('button', { name: 'Crear sucursal' }));

it('comes prefilled with the data of the main store and sends it', async () => {
  open('SEPARATE_TAX_ID');
  await waitFor(() => expect(field('Correo de la sucursal').value).toBe('padre@x.co'));
  expect(field('Nombre').value).toBe('Tienda Padre');

  submit();

  await waitFor(() => expect(createBranchApi).toHaveBeenCalledWith({
    name: 'Tienda Padre', email: 'padre@x.co', phone: '300111', address: 'Calle 1', taxId: '900123',
  }));
});

it('keeps what the owner changes, including a cleared field', async () => {
  open('SEPARATE_TAX_ID');
  await waitFor(() => expect(field('Teléfono').value).toBe('300111'));

  fireEvent.change(field('Nombre'), { target: { value: 'Norte' } });
  fireEvent.change(field('Teléfono'), { target: { value: '' } });
  submit();

  await waitFor(() => expect(createBranchApi).toHaveBeenCalledWith({
    name: 'Norte', email: 'padre@x.co', phone: null, address: 'Calle 1', taxId: '900123',
  }));
});

it('shows the shared tax id without sending it', async () => {
  open('SHARED_TAX_ID');
  await waitFor(() => expect(field('NIT').value).toBe('900123'));
  expect(field('NIT').disabled).toBe(true);

  submit();

  await waitFor(() => expect(createBranchApi).toHaveBeenCalledWith(expect.objectContaining({ taxId: null })));
});

it('can still be filled by hand when the main store data cannot be loaded', async () => {
  getBranchDefaultsApi.mockRejectedValue(new Error('Sin conexión'));
  open('SEPARATE_TAX_ID');

  await screen.findByText('Sin conexión');
  expect(field('Correo de la sucursal').value).toBe('');
});
