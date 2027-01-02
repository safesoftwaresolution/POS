import React from 'react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import SubscriptionsBento from './SubscriptionsBento';
import { changeBackofficeStorePlanApi, getStorePlanUsageApi } from '../../services/backoffice/storesApi';
import { approvePlanRequestApi, getReferenceMatchesApi, getSubscriptionsApi } from '../../services/backoffice/subscriptionsApi';

vi.mock('../../services/backoffice/storesApi', () => ({
  getPlansApi: vi.fn().mockResolvedValue([{ code: 'BASIC', name: 'Emprende' }, { code: 'PRO', name: 'Negocio' }]),
  getStorePlanUsageApi: vi.fn(),
  changeBackofficeStorePlanApi: vi.fn(),
}));
vi.mock('../../services/backoffice/subscriptionsApi', () => ({
  getSubscriptionsApi: vi.fn(),
  getPlanRequestsApi: vi.fn().mockResolvedValue({ content: [], totalElements: 0, totalPages: 0 }),
  approvePlanRequestApi: vi.fn(),
  rejectPlanRequestApi: vi.fn(),
  getReferenceMatchesApi: vi.fn(),
  getStoreSubscriptionApi: vi.fn().mockResolvedValue(null),
  setStoreSubscriptionApi: vi.fn(),
}));
vi.mock('../../services/backoffice/paymentsApi', () => ({ getPaymentIssuesApi: vi.fn().mockResolvedValue([]) }));

const inDays = (n) => new Date(Date.now() + n * 86400000).toISOString().slice(0, 19);
const usage = (storeId, storeName, mainStoreId = null) => ({
  storeId, storeName, planCode: 'BASIC', planName: 'Emprende', activeUsers: 1, maxActiveUsers: 3,
  mainStoreId, mainStoreName: mainStoreId ? 'Lejana' : null,
});
const subscription = (storeId, over = {}) => ({
  storeId, status: 'ACTIVE', kind: 'PAID', planCode: 'BASIC', currentPeriodEnd: inDays(90), pendingRequest: null, ...over,
});
const pending = {
  id: 7, storeId: 2, storeName: 'Pronta', planName: 'Negocio', billingCycle: 'MONTHLY', amount: 99900,
  status: 'PENDING', paymentChannel: 'SUPPORT',
};

const open = (url = '/backoffice/plans') => render(
  <MemoryRouter initialEntries={[url]}><SubscriptionsBento /></MemoryRouter>,
);
const rowOf = async (name) => (await screen.findByText(name)).closest('tr');
const storeNames = () => screen.getAllByRole('row').slice(1).map((r) => r.querySelector('td p').textContent);

beforeEach(() => {
  vi.clearAllMocks();
  getStorePlanUsageApi.mockResolvedValue([
    usage(1, 'Lejana'), usage(2, 'Pronta'), usage(3, 'Vencida'), usage(4, 'Sucursal Norte', 1), usage(5, 'Nueva'),
  ]);
  // The API answers the earliest end first.
  getSubscriptionsApi.mockResolvedValue([
    subscription(3, { status: 'READ_ONLY', currentPeriodEnd: inDays(-30) }),
    subscription(2, { currentPeriodEnd: inDays(3), pendingRequest: pending }),
    subscription(1),
  ]);
  getReferenceMatchesApi.mockResolvedValue([]);
});
afterEach(cleanup);

it('lists one row per store that owns a plan, the earliest end first', async () => {
  open();
  await screen.findByText('Pronta');

  expect(storeNames()).toEqual(['Vencida', 'Pronta', 'Lejana', 'Nueva']);
  expect(within(await rowOf('Lejana')).getByText('1 sucursal')).toBeTruthy();
  expect(within(await rowOf('Nueva')).getByText('Sin suscripción')).toBeTruthy();
});

it('filters the expiring, the expired and the ones with a pending request', async () => {
  open();
  await screen.findByText('Pronta');

  fireEvent.click(screen.getByRole('tab', { name: 'Por vencer' }));
  expect(storeNames()).toEqual(['Pronta']);
  fireEvent.click(screen.getByRole('tab', { name: 'Vencidos' }));
  expect(storeNames()).toEqual(['Vencida']);
  fireEvent.click(screen.getByRole('tab', { name: 'Con solicitud' }));
  expect(storeNames()).toEqual(['Pronta']);
});

it('says in singular that one day is left', async () => {
  getSubscriptionsApi.mockResolvedValue([subscription(1, { currentPeriodEnd: inDays(1) })]);
  open();

  expect(within(await rowOf('Lejana')).getByText('Queda 1 día')).toBeTruthy();
});

it('approves the pending request from the row of the store', async () => {
  approvePlanRequestApi.mockResolvedValue({});
  open();
  fireEvent.click(within(await rowOf('Pronta')).getByRole('button', { name: 'Aprobar' }));

  fireEvent.change(screen.getByLabelText('Referencia del pago'), { target: { value: 'TRX-1' } });
  fireEvent.click(screen.getByRole('button', { name: 'Confirmar aprobación' }));

  await waitFor(() => expect(approvePlanRequestApi).toHaveBeenCalledWith(7, 'TRX-1'));
  await waitFor(() => expect(getSubscriptionsApi.mock.calls.length).toBeGreaterThan(1));
});

it('offers no decision on a request that is being paid online', async () => {
  getSubscriptionsApi.mockResolvedValue([subscription(2, { pendingRequest: { ...pending, paymentChannel: 'ONLINE' } })]);
  open();

  const row = await rowOf('Pronta');
  expect(within(row).getByText(/Pago en línea sin terminar/)).toBeTruthy();
  expect(within(row).queryByRole('button', { name: 'Aprobar' })).toBeNull();
});

it('changes the plan and opens the period of a store from its row', async () => {
  changeBackofficeStorePlanApi.mockResolvedValue({});
  open();
  const row = await rowOf('Lejana');

  fireEvent.change(within(row).getByLabelText('Plan de Lejana'), { target: { value: 'PRO' } });
  await waitFor(() => expect(changeBackofficeStorePlanApi).toHaveBeenCalledWith(1, 'PRO'));

  fireEvent.click(within(await rowOf('Lejana')).getByRole('button', { name: 'Vencimiento' }));
  expect(await screen.findByText('Suscripción de Lejana')).toBeTruthy();
});

it('opens the request history from its address', async () => {
  open('/backoffice/plans?tab=requests');

  expect(await screen.findByLabelText('Estado')).toBeTruthy();
  expect(screen.getByRole('tab', { name: 'Historial de solicitudes' })).toBeTruthy();
});
