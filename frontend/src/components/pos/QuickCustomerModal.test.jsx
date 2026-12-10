import React from 'react';
import { afterEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import QuickCustomerModal from './QuickCustomerModal';
import { createCustomerApi } from '../../services/customersApi';

vi.mock('../../services/customersApi', () => ({ createCustomerApi: vi.fn() }));
afterEach(cleanup);

it('creates the customer with a name and an id and hands it back', async () => {
  createCustomerApi.mockResolvedValue({ id: 9, fullName: 'Ana' });
  const onCreated = vi.fn();
  render(<QuickCustomerModal onClose={() => {}} onCreated={onCreated} />);
  const save = screen.getByRole('button', { name: 'Crear y asignar' });
  expect(save.disabled).toBe(true);
  fireEvent.change(screen.getByLabelText('Nombre completo'), { target: { value: ' Ana ' } });
  fireEvent.change(screen.getByLabelText('Cédula o NIT'), { target: { value: '123' } });
  fireEvent.click(save);
  await waitFor(() => expect(onCreated).toHaveBeenCalledWith({ id: 9, fullName: 'Ana' }));
  expect(createCustomerApi).toHaveBeenCalledWith({ fullName: 'Ana', identification: '123', email: null, phone: null });
});
