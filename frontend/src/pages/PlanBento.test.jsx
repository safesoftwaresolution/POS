import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router-dom';
import PlanBento from './PlanBento';
import { getMyPlansApi } from '../services/storesApi';
import { getUserQuotaApi } from '../services/usersApi';
import {
  cancelPlanRequestApi, createPlanRequestApi, getMySubscriptionApi, payPlanOnlineApi, startPlanCheckoutApi,
  syncPlanPaymentApi,
} from '../services/subscriptionsApi';

vi.mock('../services/storesApi', () => ({ getMyPlansApi: vi.fn() }));
vi.mock('../services/usersApi', () => ({ getUserQuotaApi: vi.fn() }));
vi.mock('../services/subscriptionsApi', () => ({
  getMySubscriptionApi: vi.fn(), createPlanRequestApi: vi.fn(), cancelPlanRequestApi: vi.fn(),
  payPlanOnlineApi: vi.fn(), startPlanCheckoutApi: vi.fn(), syncPlanPaymentApi: vi.fn(),
}));
const confirm = vi.fn();
vi.mock('../hooks/useModal', () => ({ default: () => ({ confirm }) }));

const plans = [
  { code: 'BASIC', name: 'Básico', maxAdditionalUsers: 1, maxActiveUsers: 2, monthlyPrice: 49900, yearlyPrice: null },
  { code: 'PRO', name: 'Pro', maxAdditionalUsers: 5, maxActiveUsers: 6, monthlyPrice: null, yearlyPrice: 0 },
];

function LocationProbe() {
  const location = useLocation();
  return <span data-testid="search">{location.search}</span>;
}

const renderPage = (url = '/plan') => render(
  <MemoryRouter initialEntries={[url]}><PlanBento /><LocationProbe /></MemoryRouter>,
);

beforeEach(() => {
  vi.clearAllMocks();
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans });
  getUserQuotaApi.mockResolvedValue({ planName: 'Básico', activeUsers: 1, maxActiveUsers: 2, canCreateMore: true });
  getMySubscriptionApi.mockResolvedValue(null);
  confirm.mockResolvedValue(true);
});
afterEach(cleanup);

it('renders every plan with its limit and prices', async () => {
  renderPage();
  expect(await screen.findByText('Pro')).toBeTruthy();
  expect(screen.getByText('Básico', { selector: 'h3' })).toBeTruthy();
  expect(screen.getByText('Hasta 2 usuarios activos (administrador incluido)')).toBeTruthy();
  expect(screen.getByText('Hasta 6 usuarios activos (administrador incluido)')).toBeTruthy();
  expect(screen.getByText('$49.900')).toBeTruthy();
  fireEvent.click(screen.getByRole('button', { name: 'Anual' }));
  expect(screen.getByText('Gratis')).toBeTruthy();
});

it('shows "Precio por definir" with the period it can be paid in, and no suffix next to it', async () => {
  renderPage();
  await screen.findByText('Pro');
  expect(cardOf('Pro').textContent).toContain('Precio por definir');
  expect(cardOf('Pro').textContent).toContain('Disponible en pago anual');
  expect(screen.getAllByText('/mes')).toHaveLength(1);
  expect(screen.queryAllByText('/año')).toHaveLength(0);
});

it('switches every price to the yearly one and says what it saves', async () => {
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  renderPage();
  await screen.findByText('Pro');
  expect(cardOf('Básico').textContent).not.toContain('Ahorras');
  fireEvent.click(screen.getByRole('button', { name: 'Anual' }));
  expect(cardOf('Básico').textContent).toContain('$500.000/año');
  expect(cardOf('Básico').textContent).toContain('Ahorras $98.800 al año');
  expect(cardOf('Pro').textContent).toContain('Disponible en pago mensual');
});

it('has no period switch when only one period has prices', async () => {
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: catalogPlans });
  renderPage();
  await screen.findByText('Negocio');
  expect(screen.queryByRole('button', { name: 'Anual' })).toBeNull();
});

it('marks only the current plan with "Plan actual"', async () => {
  renderPage();
  await screen.findByText('Pro');
  expect(screen.getAllByText('Plan actual')).toHaveLength(1);
  expect(screen.getByText('Básico', { selector: 'h3' }).closest('div[data-plan]').getAttribute('data-plan')).toBe('BASIC');
  expect(screen.getByText('Plan actual').closest('div[data-plan]').getAttribute('data-plan')).toBe('BASIC');
});

const catalogPlans = [
  {
    code: 'BASIC', name: 'Emprendedor', maxAdditionalUsers: 1, maxActiveUsers: 2, monthlyPrice: 39900, yearlyPrice: null,
    includedDocumentsPerYear: null, billingIncluded: false, extraPacks: [],
  },
  {
    code: 'STANDARD', name: 'Negocio', maxAdditionalUsers: 4, maxActiveUsers: 5, monthlyPrice: 59900, yearlyPrice: null,
    includedDocumentsPerYear: 300, billingIncluded: true,
    extraPacks: [{ documents: 60, price: 26000 }, { documents: 140, price: 60000 }],
  },
  {
    code: 'PRO', name: 'Profesional', maxAdditionalUsers: 10, maxActiveUsers: 11, monthlyPrice: 89900, yearlyPrice: null,
    includedDocumentsPerYear: null, billingIncluded: true, extraPacks: [],
  },
];

const cardOf = (name) => screen.getByText(name, { selector: 'h3' }).closest('div[data-plan]');

it('shows on each card the documents of its billing and the extra packs', async () => {
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: catalogPlans });
  renderPage();
  await screen.findByText('Negocio');
  const business = cardOf('Negocio');
  expect(business.textContent).toContain('Facturación electrónica: 300 documentos al año');
  expect(business.textContent).toContain('Paquetes adicionales: 60 documentos × $26.000 · 140 documentos × $60.000');
});

it('shows "Sin facturación electrónica" once, without a packs line, for a plan without billing', async () => {
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: catalogPlans });
  renderPage();
  await screen.findByText('Negocio');
  expect(cardOf('Emprendedor').textContent).toContain('Sin facturación electrónica');
  expect(cardOf('Emprendedor').textContent).not.toContain('aquetes adicionales');
  expect(cardOf('Profesional').textContent).toContain('Facturación electrónica: sin definir');
});

it('does not crash on plans without the catalog fields', async () => {
  renderPage();
  await screen.findByText('Pro');
  expect(cardOf('Pro').textContent).toContain('Sin facturación electrónica');
});

it('shows the usage from the quota', async () => {
  renderPage();
  expect(await screen.findByText('1 de 2 usuarios activos')).toBeTruthy();
});

it('still renders the catalog when the store has no quota', async () => {
  getUserQuotaApi.mockResolvedValue(null);
  renderPage();
  expect(await screen.findByText('Pro')).toBeTruthy();
  expect(screen.queryByText(/usuarios activos$/)).toBeNull();
});

it('still renders the catalog when the quota call fails', async () => {
  getUserQuotaApi.mockRejectedValue(new Error('boom'));
  renderPage();
  expect(await screen.findByText('Pro')).toBeTruthy();
});

it('shows the error when the catalog cannot be loaded', async () => {
  getMyPlansApi.mockRejectedValue(new Error('Sin acceso'));
  renderPage();
  expect(await screen.findByText('Sin acceso')).toBeTruthy();
});

const trial = { status: 'TRIALING', kind: 'TRIAL', planCode: 'BASIC', currentPeriodEnd: '2026-12-09T10:00:00', pendingRequest: null };
const pending = { id: 5, planCode: 'PRO', billingCycle: 'YEARLY', amount: 500000, createdAt: '2026-12-01T10:00:00' };
const plansWithPrices = [
  { code: 'BASIC', name: 'Básico', maxAdditionalUsers: 1, maxActiveUsers: 2, monthlyPrice: 49900, yearlyPrice: 500000 },
  { code: 'PRO', name: 'Pro', maxAdditionalUsers: 5, maxActiveUsers: 6, monthlyPrice: 99900, yearlyPrice: null },
];

it('summarizes the subscription (status and end date) without repeating that it is a trial', async () => {
  getMySubscriptionApi.mockResolvedValue(trial);
  renderPage();
  expect(await screen.findByText('En prueba')).toBeTruthy();
  expect(screen.queryByText('Prueba')).toBeNull();
  expect(screen.getByText(/^Vence el .*9.*2026/)).toBeTruthy();
});

it('shows "Sin vencimiento" for a courtesy subscription', async () => {
  getMySubscriptionApi.mockResolvedValue({ status: 'ACTIVE', kind: 'COURTESY', planCode: 'BASIC', currentPeriodEnd: null, pendingRequest: null });
  renderPage();
  expect(await screen.findByText('Cortesía')).toBeTruthy();
  expect(screen.getByText('Sin vencimiento')).toBeTruthy();
});

it('labels the request button "Renovar este plan" only on the current plan', async () => {
  getMySubscriptionApi.mockResolvedValue(trial);
  renderPage();
  await screen.findByText('Pro');
  expect(screen.getAllByText('Renovar este plan')).toHaveLength(1);
  expect(screen.getAllByText('Elegir este plan')).toHaveLength(1);
});

it('asks support with the chosen plan and cycle, then reloads', async () => {
  getMySubscriptionApi.mockResolvedValue(trial);
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  createPlanRequestApi.mockResolvedValue({ id: 9 });
  renderPage();
  await screen.findByText('Pro');
  fireEvent.click(screen.getAllByText('Renovar este plan')[0]);
  fireEvent.click(await screen.findByLabelText(/Anual/));
  fireEvent.click(screen.getByText('Pagar con ayuda de soporte'));
  await waitFor(() => expect(createPlanRequestApi).toHaveBeenCalledWith({ planCode: 'BASIC', billingCycle: 'YEARLY' }));
  await waitFor(() => expect(screen.queryByText('Pagar con ayuda de soporte')).toBeNull());
  expect(getMySubscriptionApi).toHaveBeenCalledTimes(2);
});

it('disables a cycle without price and shows "Precio por definir" in the modal', async () => {
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  renderPage();
  await screen.findByText('Pro');
  fireEvent.click(screen.getByText('Elegir este plan'));
  const yearly = await screen.findByLabelText(/Anual/);
  expect(yearly.disabled).toBe(true);
  expect(screen.getByLabelText(/Mensual/).disabled).toBe(false);
  fireEvent.click(screen.getByText('Pagar con ayuda de soporte'));
  await waitFor(() => expect(createPlanRequestApi).toHaveBeenCalledWith({ planCode: 'PRO', billingCycle: 'MONTHLY' }));
});

it('shows the backend error inside the modal and keeps it open', async () => {
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  createPlanRequestApi.mockRejectedValue(new Error('Ya tienes una solicitud pendiente'));
  renderPage();
  await screen.findByText('Pro');
  fireEvent.click(screen.getByText('Elegir este plan'));
  fireEvent.click(await screen.findByText('Pagar con ayuda de soporte'));
  expect(await screen.findByText('Ya tienes una solicitud pendiente')).toBeTruthy();
  expect(screen.getByText('Pagar con ayuda de soporte')).toBeTruthy();
});

it('with a pending request: shows it, disables every request button and cancels after confirming', async () => {
  getMySubscriptionApi.mockResolvedValue({ ...trial, pendingRequest: pending });
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  cancelPlanRequestApi.mockResolvedValue(true);
  renderPage();
  expect(await screen.findByText(/^Plan Pro anual · \$500\.000$/)).toBeTruthy();
  for (const button of [...screen.getAllByText('Renovar este plan'), ...screen.getAllByText('Elegir este plan')]) {
    expect(button.closest('button').disabled).toBe(true);
  }
  fireEvent.click(screen.getByText('Cancelar solicitud'));
  await waitFor(() => expect(cancelPlanRequestApi).toHaveBeenCalledWith(5));
  expect(confirm).toHaveBeenCalled();
  await waitFor(() => expect(getMySubscriptionApi).toHaveBeenCalledTimes(2));
});

it('does not cancel when the confirmation is declined', async () => {
  getMySubscriptionApi.mockResolvedValue({ ...trial, pendingRequest: pending });
  confirm.mockResolvedValue(false);
  renderPage();
  fireEvent.click(await screen.findByText('Cancelar solicitud'));
  await waitFor(() => expect(confirm).toHaveBeenCalled());
  expect(cancelPlanRequestApi).not.toHaveBeenCalled();
});

it('keeps the page working when the subscription lookup fails and links to support', async () => {
  getMySubscriptionApi.mockRejectedValue(new Error('boom'));
  renderPage();
  expect(await screen.findByText('Pro')).toBeTruthy();
  expect(screen.getByText('soporte').getAttribute('href')).toBe('/support');
});

const online = { ...trial, onlinePaymentAvailable: true };
const payable = { ...online, pendingRequest: { ...pending, paymentChannel: 'ONLINE' } };

const stubLocation = async (run) => {
  const assign = vi.fn();
  const reload = vi.fn();
  vi.stubGlobal('location', { ...window.location, assign, reload });
  try {
    await run({ assign, reload });
  } finally {
    vi.unstubAllGlobals();
  }
};

it('pays online in one step: chooses the plan and goes to Wompi without a request to send first', () => stubLocation(async ({ assign }) => {
  getMySubscriptionApi.mockResolvedValue(online);
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  payPlanOnlineApi.mockResolvedValue({ checkoutUrl: 'https://checkout.wompi.co/p/?b=1' });
  renderPage();
  fireEvent.click(await screen.findByText('Elegir este plan'));
  fireEvent.click(await screen.findByText('Pagar en línea'));
  await waitFor(() => expect(assign).toHaveBeenCalledWith('https://checkout.wompi.co/p/?b=1'));
  expect(payPlanOnlineApi).toHaveBeenCalledWith({ planCode: 'PRO', billingCycle: 'MONTHLY' });
  expect(createPlanRequestApi).not.toHaveBeenCalled();
}));

it('offers both ways to pay, and only support when online payment is off', async () => {
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  getMySubscriptionApi.mockResolvedValue(online);
  const { unmount } = renderPage();
  fireEvent.click(await screen.findByText('Elegir este plan'));
  expect(await screen.findByText('Pagar en línea')).toBeTruthy();
  expect(screen.getByText('Pagar con ayuda de soporte')).toBeTruthy();
  unmount();
  getMySubscriptionApi.mockResolvedValue({ ...trial, onlinePaymentAvailable: false });
  renderPage();
  fireEvent.click(await screen.findByText('Elegir este plan'));
  expect(await screen.findByText('Pagar con ayuda de soporte')).toBeTruthy();
  expect(screen.queryByText('Pagar en línea')).toBeNull();
});

it('does not offer online payment for a free period', async () => {
  getMySubscriptionApi.mockResolvedValue(online);
  renderPage();
  fireEvent.click(await screen.findByText('Elegir este plan'));
  expect(await screen.findByText('Pagar con ayuda de soporte')).toBeTruthy();
  expect(screen.queryByText('Pagar en línea')).toBeNull();
});

it('keeps the modal open with the error when the online payment cannot start', async () => {
  getMySubscriptionApi.mockResolvedValue(online);
  getMyPlansApi.mockResolvedValue({ currentPlanCode: 'BASIC', plans: plansWithPrices });
  payPlanOnlineApi.mockRejectedValue(new Error('Los pagos en línea no están disponibles'));
  renderPage();
  fireEvent.click(await screen.findByText('Elegir este plan'));
  fireEvent.click(await screen.findByText('Pagar en línea'));
  expect(await screen.findByText('Los pagos en línea no están disponibles')).toBeTruthy();
  expect(screen.getByText('Pagar con ayuda de soporte').closest('button').disabled).toBe(false);
});

it('reloads when the browser brings the page back from Wompi as it was left', () => stubLocation(async ({ reload }) => {
  renderPage();
  await screen.findByText('Pro');
  window.dispatchEvent(new Event('pageshow'));
  expect(reload).not.toHaveBeenCalled();
  window.dispatchEvent(Object.assign(new Event('pageshow'), { persisted: true }));
  expect(reload).toHaveBeenCalledTimes(1);
}));

it('names an unfinished online payment differently from a request sent to support', async () => {
  getMySubscriptionApi.mockResolvedValue(payable);
  const { unmount } = renderPage();
  expect(await screen.findByText('Tienes un pago sin terminar')).toBeTruthy();
  expect(screen.getByText('Cancelar pago')).toBeTruthy();
  unmount();
  getMySubscriptionApi.mockResolvedValue({ ...online, pendingRequest: { ...pending, paymentChannel: 'SUPPORT' } });
  renderPage();
  expect(await screen.findByText('Solicitud enviada a soporte')).toBeTruthy();
  expect(screen.getByText('Prefiero pagar en línea')).toBeTruthy();
  expect(screen.queryByText('Continuar con el pago')).toBeNull();
});
const pendingResult = { reference: 'PLAN-5-x', status: 'PENDING', statusMessage: null, planRequestStatus: 'PENDING', paymentApplied: false };
const PROCESS_MESSAGE = 'Tu pago está en proceso. Te avisaremos cuando Wompi lo confirme.';

it('offers no online payment for a pending request when it is not available or the flag is absent', async () => {
  getMySubscriptionApi.mockResolvedValue({ ...payable, onlinePaymentAvailable: false });
  const { unmount } = renderPage();
  expect(await screen.findByText(/^El pago en línea no está disponible ahora/)).toBeTruthy();
  expect(screen.queryByText('Continuar con el pago')).toBeNull();
  unmount();
  getMySubscriptionApi.mockResolvedValue({ ...trial, pendingRequest: pending });
  renderPage();
  await screen.findByText('Solicitud enviada a soporte');
  expect(screen.queryByText('Prefiero pagar en línea')).toBeNull();
});

it('continues the unfinished payment and sends the browser to checkoutUrl', () => stubLocation(async ({ assign }) => {
  getMySubscriptionApi.mockResolvedValue(payable);
  startPlanCheckoutApi.mockResolvedValue({ checkoutUrl: 'https://checkout.wompi.co/p/?a=1' });
  renderPage();
  fireEvent.click(await screen.findByText('Continuar con el pago'));
  await waitFor(() => expect(assign).toHaveBeenCalledWith('https://checkout.wompi.co/p/?a=1'));
  expect(startPlanCheckoutApi).toHaveBeenCalledWith(5);
}));

it('shows the backend error on the card when the checkout fails', async () => {
  getMySubscriptionApi.mockResolvedValue(payable);
  startPlanCheckoutApi.mockRejectedValue(new Error('Ya hay un pago en proceso para esta solicitud'));
  renderPage();
  fireEvent.click(await screen.findByText('Continuar con el pago'));
  const error = await screen.findByText('Ya hay un pago en proceso para esta solicitud');
  expect(screen.getByTestId('pending-request').contains(error)).toBe(true);
});

it('does not call the sync endpoint when the page opens without id', async () => {
  renderPage();
  await screen.findByText('Pro');
  expect(syncPlanPaymentApi).not.toHaveBeenCalled();
});

it('on return with ?id= and APPROVED: shows the message, reloads and removes id from the URL', async () => {
  syncPlanPaymentApi.mockResolvedValue({ ...pendingResult, status: 'APPROVED', planRequestStatus: 'APPROVED', paymentApplied: true });
  renderPage('/plan?id=1234-5-6');
  expect(await screen.findByText('Pago aprobado. Tu plan quedó activo.')).toBeTruthy();
  expect(syncPlanPaymentApi).toHaveBeenCalledWith('1234-5-6');
  await waitFor(() => expect(screen.getByTestId('search').textContent).toBe(''));
  await waitFor(() => expect(getMySubscriptionApi).toHaveBeenCalledTimes(2));
});

it('on return with an APPROVED payment that was not applied: asks to contact support instead of announcing the plan', async () => {
  syncPlanPaymentApi.mockResolvedValue({ ...pendingResult, status: 'APPROVED', planRequestStatus: 'CANCELED' });
  renderPage('/plan?id=1234-5-6');
  expect(await screen.findByText(/^Recibimos tu pago, pero no pudimos aplicarlo a tu plan\..*PLAN-5-x\.$/)).toBeTruthy();
  expect(screen.queryByText('Pago aprobado. Tu plan quedó activo.')).toBeNull();
});

it('shows the statusMessage of a DECLINED payment and the reference of a MISMATCH', async () => {
  syncPlanPaymentApi.mockResolvedValue({ ...pendingResult, status: 'DECLINED', statusMessage: 'Fondos insuficientes' });
  const { unmount } = renderPage('/plan?id=a1');
  expect(await screen.findByText('El pago no se aprobó: Fondos insuficientes. Puedes intentarlo de nuevo.')).toBeTruthy();
  unmount();
  syncPlanPaymentApi.mockResolvedValue({ ...pendingResult, status: 'MISMATCH' });
  renderPage('/plan?id=a2');
  expect(await screen.findByText('No pudimos aplicar el pago. Escríbenos a soporte con la referencia PLAN-5-x.')).toBeTruthy();
});

it('shows the backend message when the sync fails and still removes id', async () => {
  syncPlanPaymentApi.mockRejectedValue(new Error('No se pudo consultar el pago en Wompi'));
  renderPage('/plan?id=a1');
  expect(await screen.findByText('No se pudo consultar el pago en Wompi')).toBeTruthy();
  await waitFor(() => expect(screen.getByTestId('search').textContent).toBe(''));
});

it('repeats every 3 s while PENDING and stops when it turns APPROVED', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  try {
    syncPlanPaymentApi
      .mockResolvedValueOnce(pendingResult)
      .mockResolvedValueOnce(pendingResult)
      .mockResolvedValue({ ...pendingResult, status: 'APPROVED', planRequestStatus: 'APPROVED', paymentApplied: true });
    renderPage('/plan?id=a1');
    await waitFor(() => expect(syncPlanPaymentApi).toHaveBeenCalledTimes(1));
    await act(async () => { await vi.advanceTimersByTimeAsync(3000); });
    expect(syncPlanPaymentApi).toHaveBeenCalledTimes(2);
    await act(async () => { await vi.advanceTimersByTimeAsync(3000); });
    expect(await screen.findByText('Pago aprobado. Tu plan quedó activo.')).toBeTruthy();
    expect(syncPlanPaymentApi).toHaveBeenCalledTimes(3);
    await act(async () => { await vi.advanceTimersByTimeAsync(30000); });
    expect(syncPlanPaymentApi).toHaveBeenCalledTimes(3);
  } finally {
    vi.useRealTimers();
  }
});

it('gives up after 20 PENDING answers with the in-process message', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  try {
    syncPlanPaymentApi.mockResolvedValue(pendingResult);
    renderPage('/plan?id=a1');
    await waitFor(() => expect(syncPlanPaymentApi).toHaveBeenCalledTimes(1));
    await act(async () => { await vi.advanceTimersByTimeAsync(3000 * 25); });
    expect(syncPlanPaymentApi).toHaveBeenCalledTimes(20);
    expect(await screen.findByText(PROCESS_MESSAGE)).toBeTruthy();
    expect(screen.getByTestId('search').textContent).toBe('');
  } finally {
    vi.useRealTimers();
  }
});

it('stops polling when the page unmounts', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  try {
    syncPlanPaymentApi.mockResolvedValue(pendingResult);
    const { unmount } = renderPage('/plan?id=a1');
    await waitFor(() => expect(syncPlanPaymentApi).toHaveBeenCalledTimes(1));
    unmount();
    await act(async () => { await vi.advanceTimersByTimeAsync(30000); });
    expect(syncPlanPaymentApi).toHaveBeenCalledTimes(1);
  } finally {
    vi.useRealTimers();
  }
});

it('shows an approval made elsewhere without reloading the page', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true });
  try {
    getMySubscriptionApi.mockResolvedValue({ ...trial, pendingRequest: pending });
    renderPage();
    expect(await screen.findByText('En prueba')).toBeTruthy();

    getMySubscriptionApi.mockResolvedValue({ ...trial, status: 'ACTIVE', kind: 'PAID', pendingRequest: null });
    await act(() => vi.advanceTimersByTimeAsync(15000));

    expect(await screen.findByText('Activa')).toBeTruthy();
    expect(screen.queryByText('En prueba')).toBeNull();
  } finally {
    vi.useRealTimers();
  }
});
