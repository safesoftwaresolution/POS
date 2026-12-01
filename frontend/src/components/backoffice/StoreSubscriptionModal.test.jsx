import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import StoreSubscriptionModal from './StoreSubscriptionModal';
import { getStoreSubscriptionApi, setStoreSubscriptionApi } from '../../services/backoffice/subscriptionsApi';

vi.mock('../../services/backoffice/subscriptionsApi', () => ({
  getStoreSubscriptionApi: vi.fn(), setStoreSubscriptionApi: vi.fn(),
}));

const store = { id: 9, name: 'Tienda Nueve' };
const paid = {
  storeId: 9, status: 'PAST_DUE', kind: 'PAID', planCode: 'PRO',
  currentPeriodStart: '2026-11-01T00:00:00', currentPeriodEnd: '2026-11-30T23:59:59', graceEndsAt: '2026-12-03T23:59:59',
};

const renderModal = () => render(<StoreSubscriptionModal store={store} onClose={() => {}} />);
const notFound = () => Object.assign(new Error('No encontrado'), { status: 404 });

beforeEach(() => {
  vi.clearAllMocks();
  getStoreSubscriptionApi.mockResolvedValue(paid);
});
afterEach(cleanup);

it('shows the current status, kind, plan and period end', async () => {
  renderModal();
  expect(await screen.findByText('En gracia')).toBeTruthy();
  expect(screen.getByText('Pagada')).toBeTruthy();
  expect(screen.getByText('PRO')).toBeTruthy();
  expect(screen.getByText(/30 de noviembre de 2026/)).toBeTruthy();
  expect(getStoreSubscriptionApi).toHaveBeenCalledWith(9);
});

it('says the store has no subscription on a 404', async () => {
  getStoreSubscriptionApi.mockRejectedValue(notFound());
  renderModal();
  expect(await screen.findByText('Este local aún no tiene suscripción.')).toBeTruthy();
});

it('requires a reason and a date (or courtesy) before saving', async () => {
  renderModal();
  const save = (await screen.findByText('Guardar')).closest('button');
  expect(save.disabled).toBe(true);
  fireEvent.change(screen.getByLabelText('Vence el'), { target: { value: '2027-01-31' } });
  expect(save.disabled).toBe(true);
  fireEvent.change(screen.getByLabelText('Motivo'), { target: { value: '   ' } });
  expect(save.disabled).toBe(true);
  fireEvent.change(screen.getByLabelText('Motivo'), { target: { value: 'Pago por transferencia' } });
  expect(save.disabled).toBe(false);
});

it('sends the date as YYYY-MM-DD and shows the returned state', async () => {
  setStoreSubscriptionApi.mockResolvedValue({ ...paid, status: 'ACTIVE', currentPeriodEnd: '2027-01-31T23:59:59' });
  renderModal();
  fireEvent.change(await screen.findByLabelText('Vence el'), { target: { value: '2027-01-31' } });
  fireEvent.change(screen.getByLabelText('Motivo'), { target: { value: ' Pago por transferencia ' } });
  fireEvent.click(screen.getByText('Guardar'));
  await waitFor(() => expect(setStoreSubscriptionApi).toHaveBeenCalledWith(9, {
    currentPeriodEnd: '2027-01-31', reason: 'Pago por transferencia',
  }));
  expect(await screen.findByText('Activa')).toBeTruthy();
  expect(screen.getByText(/31 de enero de 2027/)).toBeTruthy();
});

it('sends null for courtesy and ignores the date', async () => {
  setStoreSubscriptionApi.mockResolvedValue({ ...paid, status: 'ACTIVE', kind: 'COURTESY', currentPeriodEnd: null, graceEndsAt: null });
  renderModal();
  fireEvent.change(await screen.findByLabelText('Vence el'), { target: { value: '2027-01-31' } });
  fireEvent.click(screen.getByLabelText('Cortesía (sin vencimiento)'));
  expect(screen.getByLabelText('Vence el').disabled).toBe(true);
  fireEvent.change(screen.getByLabelText('Motivo'), { target: { value: 'Aliado' } });
  fireEvent.click(screen.getByText('Guardar'));
  await waitFor(() => expect(setStoreSubscriptionApi).toHaveBeenCalledWith(9, { currentPeriodEnd: null, reason: 'Aliado' }));
  expect(await screen.findByText('Sin vencimiento')).toBeTruthy();
});

it('shows the backend error when saving fails', async () => {
  setStoreSubscriptionApi.mockRejectedValue(new Error('El motivo es obligatorio'));
  renderModal();
  fireEvent.click(await screen.findByLabelText('Cortesía (sin vencimiento)'));
  fireEvent.change(screen.getByLabelText('Motivo'), { target: { value: 'x' } });
  fireEvent.click(screen.getByText('Guardar'));
  expect(await screen.findByText('El motivo es obligatorio')).toBeTruthy();
});

it('shows a load error other than 404', async () => {
  getStoreSubscriptionApi.mockRejectedValue(new Error('Sin acceso'));
  renderModal();
  expect(await screen.findByText('Sin acceso')).toBeTruthy();
});
