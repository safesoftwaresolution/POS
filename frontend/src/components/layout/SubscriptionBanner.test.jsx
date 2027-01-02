import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import SubscriptionBanner from './SubscriptionBanner';
import { AuthContext } from '../../context/contexts';
import { SUBSCRIPTION_READ_ONLY_EVENT } from '../../services/http';
import { getMySubscriptionApi } from '../../services/subscriptionsApi';

vi.mock('../../services/subscriptionsApi', () => ({ getMySubscriptionApi: vi.fn() }));

const renderBanner = (role = 'ADMINISTRATOR') => render(
  <AuthContext.Provider value={{ user: { role } }}>
    <MemoryRouter><SubscriptionBanner /></MemoryRouter>
  </AuthContext.Provider>,
);
const inDays = (n) => {
  const d = new Date();
  d.setDate(d.getDate() + n);
  d.setHours(12, 0, 0, 0);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}T12:00:00`;
};

beforeEach(() => vi.clearAllMocks());
afterEach(cleanup);

it('shows the trial days left and a "Mi plan" link for the administrator', async () => {
  getMySubscriptionApi.mockResolvedValue({ status: 'TRIALING', currentPeriodEnd: inDays(3) });
  renderBanner();
  expect(await screen.findByText('Estás en el período de prueba: te quedan 3 días.')).toBeTruthy();
  expect(screen.getByText('Ir a Mi plan').closest('a').getAttribute('href')).toBe('/plan');
  expect(screen.queryByText('Pídele al administrador del local que renueve el plan.')).toBeNull();
});

it('asks other roles to talk to the administrator instead of linking', async () => {
  getMySubscriptionApi.mockResolvedValue({ status: 'READ_ONLY' });
  renderBanner('SELLER');
  expect(await screen.findByText(/Tu local está en solo lectura/)).toBeTruthy();
  expect(screen.getByText('Pídele al administrador del local que renueve el plan.')).toBeTruthy();
  expect(screen.queryByText('Ir a Mi plan')).toBeNull();
});

it('shows the grace deadline for PAST_DUE', async () => {
  getMySubscriptionApi.mockResolvedValue({ status: 'PAST_DUE', graceEndsAt: '2026-12-04T23:59:59' });
  renderBanner();
  expect(await screen.findByText(/^Tu plan venció\. Tienes hasta el .* para renovarlo/)).toBeTruthy();
});

it.each([
  ['ACTIVE', { status: 'ACTIVE' }],
  ['no subscription', null],
])('renders nothing for %s', async (_name, value) => {
  getMySubscriptionApi.mockResolvedValue(value);
  const { container } = renderBanner();
  await waitFor(() => expect(getMySubscriptionApi).toHaveBeenCalled());
  await act(async () => {});
  expect(container.textContent).toBe('');
});

it('renders nothing when the lookup fails', async () => {
  getMySubscriptionApi.mockRejectedValue(new Error('boom'));
  const { container } = renderBanner();
  await waitFor(() => expect(getMySubscriptionApi).toHaveBeenCalled());
  await act(async () => {});
  expect(container.textContent).toBe('');
});

it('reloads silently when the read-only event fires', async () => {
  getMySubscriptionApi.mockResolvedValueOnce({ status: 'ACTIVE' });
  renderBanner();
  await waitFor(() => expect(getMySubscriptionApi).toHaveBeenCalledTimes(1));
  getMySubscriptionApi.mockResolvedValue({ status: 'READ_ONLY' });
  act(() => { window.dispatchEvent(new Event(SUBSCRIPTION_READ_ONLY_EVENT)); });
  expect(await screen.findByText(/Tu local está en solo lectura/)).toBeTruthy();
  expect(getMySubscriptionApi).toHaveBeenCalledTimes(2);
});

it('drops the notice within a minute of the plan being approved', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  try {
    getMySubscriptionApi.mockResolvedValue({ status: 'READ_ONLY' });
    renderBanner();
    expect(await screen.findByText(/Tu local está en solo lectura/)).toBeTruthy();

    getMySubscriptionApi.mockResolvedValue({ status: 'ACTIVE' });
    await act(() => vi.advanceTimersByTimeAsync(60000));

    expect(screen.queryByText(/Tu local está en solo lectura/)).toBeNull();
  } finally {
    vi.useRealTimers();
  }
});
