import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import NewStoreUserModal from './NewStoreUserModal';
import { createStoreUserApi } from '../../services/backoffice/usersDirectoryApi';
import { getBackofficeStoresApi } from '../../services/backoffice/storesApi';

vi.mock('../../services/backoffice/usersDirectoryApi', () => ({ createStoreUserApi: vi.fn() }));
vi.mock('../../services/backoffice/storesApi', () => ({ getBackofficeStoresApi: vi.fn() }));

const onClose = vi.fn();
const onSaved = vi.fn();

const renderModal = () => render(<NewStoreUserModal initialStoreId="9" onClose={onClose} onSaved={onSaved} />);

const fill = (label, value) => fireEvent.change(screen.getByLabelText(label, { exact: false }), { target: { value } });

const fillForm = async () => {
  await screen.findByText('Tienda Nueve');
  fill('Nombre completo', ' Ana Pérez ');
  fill('Usuario', 'ana.p');
  fill('Correo', 'ana@tienda.test');
  fill('Contraseña', 'Clave1234');
};

beforeEach(() => {
  vi.clearAllMocks();
  getBackofficeStoresApi.mockResolvedValue({ content: [{ id: 9, name: 'Tienda Nueve' }] });
});
afterEach(cleanup);

it('creates the user in the preselected store and reports it', async () => {
  createStoreUserApi.mockResolvedValue({ fullName: 'Ana Pérez' });
  renderModal();
  await fillForm();

  fireEvent.click(screen.getByText('Crear usuario'));

  await waitFor(() => expect(onSaved).toHaveBeenCalledWith({ fullName: 'Ana Pérez' }));
  expect(createStoreUserApi).toHaveBeenCalledWith({
    fullName: 'Ana Pérez', username: 'ana.p', email: 'ana@tienda.test', password: 'Clave1234', role: 'SELLER', storeId: 9,
    documentType: '', documentNumber: '',
  });
  expect(onClose).toHaveBeenCalled();
});

it('sends the identity document, and refuses a number without a type', async () => {
  createStoreUserApi.mockResolvedValue({ fullName: 'Ana Pérez' });
  renderModal();
  await fillForm();
  fill('Número de documento', '1020304050');

  fireEvent.click(screen.getByText('Crear usuario'));
  expect(await screen.findByText('Completa el tipo y el número de documento, o deja ambos vacíos.')).toBeTruthy();
  expect(createStoreUserApi).not.toHaveBeenCalled();

  fill('Tipo de documento', 'CC');
  fireEvent.click(screen.getByText('Crear usuario'));
  await waitFor(() => expect(createStoreUserApi).toHaveBeenCalledWith(
    expect.objectContaining({ documentType: 'CC', documentNumber: '1020304050' })));
});

it('shows the server error and stays open', async () => {
  createStoreUserApi.mockRejectedValue(new Error('El nombre de usuario ya está registrado'));
  renderModal();
  await fillForm();

  fireEvent.click(screen.getByText('Crear usuario'));

  expect(await screen.findByText('El nombre de usuario ya está registrado')).toBeTruthy();
  expect(onClose).not.toHaveBeenCalled();
});
