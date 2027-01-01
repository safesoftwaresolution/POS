import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import PlanRequestsBento from './PlanRequestsBento';
import { formatDateTimeFull } from '../../utils/format';
import { getPaymentIssuesApi } from '../../services/backoffice/paymentsApi';
import {
  approvePlanRequestApi, getPlanRequestsApi, getReferenceMatchesApi, rejectPlanRequestApi,
} from '../../services/backoffice/subscriptionsApi';

vi.mock('../../services/backoffice/subscriptionsApi', () => ({
  getPlanRequestsApi: vi.fn(), approvePlanRequestApi: vi.fn(), rejectPlanRequestApi: vi.fn(), getReferenceMatchesApi: vi.fn(),
}));

vi.mock('../../services/backoffice/paymentsApi', () => ({ getPaymentIssuesApi: vi.fn() }));

const issue = (over = {}) => ({
  reference: 'PLAN-1-AB', transactionId: 'TX-9', storeId: 4, storeName: 'Tienda Dos', amount: 45000, environment: 'PRODUCTION',
  finalizedAt: '2026-12-02T10:00:00', reason: 'APPROVED_BY_ANOTHER_PAYMENT', requestStatus: 'APPROVED', ...over,
});

const request = (over = {}) => ({
  id: 1, storeId: 4, storeName: 'Tienda Uno', planCode: 'PRO', planName: 'Pro', billingCycle: 'MONTHLY', amount: 99900,
  status: 'PENDING', requestedBy: 'ana', createdAt: '2026-12-01T10:00:00', reviewedBy: null, reviewedAt: null,
  paymentReference: null, rejectionReason: null, ...over,
});
const page = (content, over = {}) => ({ content, totalElements: content.length, totalPages: 1, number: 0, size: 20, ...over });

beforeEach(() => {
  vi.clearAllMocks();
  getPlanRequestsApi.mockResolvedValue(page([request()]));
  getReferenceMatchesApi.mockResolvedValue([]);
  getPaymentIssuesApi.mockResolvedValue([]);
});
afterEach(cleanup);

it('shows nothing about payments when none needs review', async () => {
  render(<PlanRequestsBento />);
  await screen.findByText('Tienda Uno');
  expect(getPaymentIssuesApi).toHaveBeenCalledTimes(1);
  expect(screen.queryByText(/Pagos en línea por revisar/)).toBeNull();
});

it('lists the online payments that activated nothing, each with its reason', async () => {
  getPaymentIssuesApi.mockResolvedValue([
    issue(),
    issue({ reference: 'PLAN-2-AB', reason: 'REQUEST_NOT_APPROVED', requestStatus: 'CANCELED', environment: 'SANDBOX' }),
    issue({ reference: 'PLAN-3-AB', reason: 'AMOUNT_MISMATCH' }),
    issue({ reference: 'PLAN-4-AB', reason: 'REQUEST_MISSING', requestStatus: null }),
  ]);
  render(<PlanRequestsBento />);
  expect(await screen.findByText('Pagos en línea por revisar (4)')).toBeTruthy();
  expect(screen.getAllByText('Tienda Dos')).toHaveLength(4);
  expect(screen.getAllByText('$45.000')).toHaveLength(4);
  expect(screen.getByText('PLAN-1-AB')).toBeTruthy();
  expect(screen.getAllByText('TX-9')).toHaveLength(4);
  expect(screen.getByText('La solicitud ya se había aprobado con otro pago')).toBeTruthy();
  expect(screen.getByText('La solicitud no está aprobada (Cancelada)')).toBeTruthy();
  expect(screen.getByText('El monto o la moneda no coinciden con la solicitud')).toBeTruthy();
  expect(screen.getByText('La solicitud ya no existe')).toBeTruthy();
  expect(screen.getAllByText('Prueba')).toHaveLength(1);
});

it('says so when the payments could not be checked, and still lists the requests', async () => {
  getPaymentIssuesApi.mockRejectedValue(new Error('Sin conexión'));
  render(<PlanRequestsBento />);
  expect(await screen.findByText('No se pudieron consultar los pagos en línea por revisar: Sin conexión')).toBeTruthy();
  expect(await screen.findByText('Tienda Uno')).toBeTruthy();
});

it('lists the pending requests by default', async () => {
  render(<PlanRequestsBento />);
  expect(await screen.findByText('Tienda Uno')).toBeTruthy();
  expect(getPlanRequestsApi).toHaveBeenCalledWith('PENDING', 0, 20, 'SUPPORT');
  expect(screen.getByText('Pro')).toBeTruthy();
  expect(screen.getByText('Mensual')).toBeTruthy();
  expect(screen.getByText('$99.900')).toBeTruthy();
  expect(screen.getByText('ana')).toBeTruthy();
  expect(screen.getByText('Pendiente', { selector: 'span' })).toBeTruthy();
  expect(screen.getByText('Aprobar')).toBeTruthy();
  expect(screen.getByText('Rechazar')).toBeTruthy();
});

it('shows the reference or reason and no actions for reviewed requests', async () => {
  getPlanRequestsApi.mockResolvedValue(page([
    request({ id: 2, status: 'APPROVED', paymentReference: 'TRANSF-77' }),
    request({ id: 3, status: 'REJECTED', rejectionReason: 'No llegó el pago' }),
  ]));
  render(<PlanRequestsBento />);
  expect(await screen.findByText('TRANSF-77')).toBeTruthy();
  expect(screen.getByText('No llegó el pago')).toBeTruthy();
  expect(screen.queryByText('Aprobar')).toBeNull();
});

it('lists unfinished online payments apart, without anything to approve or reject', async () => {
  render(<PlanRequestsBento />);
  await screen.findByText('Aprobar');
  getPlanRequestsApi.mockResolvedValue(page([request({ paymentChannel: 'ONLINE' })]));
  fireEvent.change(screen.getByLabelText('Estado'), { target: { value: 'ONLINE' } });
  expect(await screen.findByText('Sin pagar')).toBeTruthy();
  expect(getPlanRequestsApi).toHaveBeenLastCalledWith('PENDING', 0, 20, 'ONLINE');
  expect(screen.getByText(/no tienes que aprobarlos/)).toBeTruthy();
  expect(screen.queryByText('Aprobar')).toBeNull();
  expect(screen.queryByText('Rechazar')).toBeNull();
});

it('tells an online payment apart from a request that support has to handle', async () => {
  getPlanRequestsApi.mockResolvedValue(page([request({ paymentChannel: 'ONLINE' }), request({ id: 2, paymentChannel: 'SUPPORT' })]));
  render(<PlanRequestsBento />);
  expect(await screen.findByText('En línea')).toBeTruthy();
  expect(screen.getByText('Con soporte')).toBeTruthy();
});

it('shows an empty message when there are no requests', async () => {
  getPlanRequestsApi.mockResolvedValue(page([]));
  render(<PlanRequestsBento />);
  expect(await screen.findByText('No hay solicitudes')).toBeTruthy();
});

it('reloads with the chosen status and goes back to the first page', async () => {
  render(<PlanRequestsBento />);
  await screen.findByText('Tienda Uno');
  fireEvent.change(screen.getByLabelText('Estado'), { target: { value: 'APPROVED' } });
  await waitFor(() => expect(getPlanRequestsApi).toHaveBeenLastCalledWith('APPROVED', 0, 20, undefined));
  fireEvent.change(screen.getByLabelText('Estado'), { target: { value: 'ALL' } });
  await waitFor(() => expect(getPlanRequestsApi).toHaveBeenLastCalledWith('ALL', 0, 20, undefined));
});

it('requires a payment reference before approving, then approves and reloads', async () => {
  approvePlanRequestApi.mockResolvedValue({});
  render(<PlanRequestsBento />);
  fireEvent.click(await screen.findByText('Aprobar'));
  const confirmButton = await screen.findByText('Confirmar aprobación');
  expect(confirmButton.closest('button').disabled).toBe(true);
  // the backend accepts at most 200 characters for the payment reference
  expect(screen.getByLabelText('Referencia del pago').maxLength).toBe(200);
  fireEvent.change(screen.getByLabelText('Referencia del pago'), { target: { value: '   ' } });
  expect(confirmButton.closest('button').disabled).toBe(true);
  fireEvent.change(screen.getByLabelText('Referencia del pago'), { target: { value: ' TRANSF-1 ' } });
  fireEvent.click(confirmButton);
  await waitFor(() => expect(approvePlanRequestApi).toHaveBeenCalledWith(1, 'TRANSF-1'));
  await waitFor(() => expect(screen.queryByText('Confirmar aprobación')).toBeNull());
  expect(getPlanRequestsApi).toHaveBeenCalledTimes(2);
});

it('shows the backend error inside the approve modal (409)', async () => {
  approvePlanRequestApi.mockRejectedValue(new Error('La solicitud ya no está pendiente'));
  render(<PlanRequestsBento />);
  fireEvent.click(await screen.findByText('Aprobar'));
  fireEvent.change(await screen.findByLabelText('Referencia del pago'), { target: { value: 'X' } });
  fireEvent.click(screen.getByText('Confirmar aprobación'));
  expect(await screen.findByText('La solicitud ya no está pendiente')).toBeTruthy();
  expect(screen.getByText('Confirmar aprobación')).toBeTruthy();
});

const match = (over = {}) => ({
  requestId: 9, storeId: 5, storeName: 'Tienda Dos', planCode: 'PRO', planName: 'Pro', billingCycle: 'YEARLY',
  reviewedAt: '2026-11-20T15:30:00', ...over,
});

const openApproveWith = async (reference) => {
  fireEvent.click(await screen.findByText('Aprobar'));
  fireEvent.change(await screen.findByLabelText('Referencia del pago'), { target: { value: reference } });
};

it('looks the reference up first and approves in one press when it is new', async () => {
  approvePlanRequestApi.mockResolvedValue({});
  render(<PlanRequestsBento />);
  await openApproveWith(' TRANSF-1 ');
  fireEvent.click(screen.getByText('Confirmar aprobación'));

  await waitFor(() => expect(approvePlanRequestApi).toHaveBeenCalledWith(1, 'TRANSF-1'));
  expect(approvePlanRequestApi).toHaveBeenCalledTimes(1);
  expect(getReferenceMatchesApi).toHaveBeenCalledTimes(1);
  expect(getReferenceMatchesApi).toHaveBeenCalledWith('TRANSF-1');
  expect(screen.queryByText(/ya se usó/)).toBeNull();
  await waitFor(() => expect(screen.queryByText('Confirmar aprobación')).toBeNull());
});

it('warns about a repeated reference without approving, then approves anyway on the second press', async () => {
  getReferenceMatchesApi.mockResolvedValue([
    match(),
    match({ requestId: 8, storeName: 'Tienda Tres', planName: 'Básico', billingCycle: 'MONTHLY', reviewedAt: '2026-10-02T09:00:00' }),
  ]);
  approvePlanRequestApi.mockResolvedValue({});
  render(<PlanRequestsBento />);
  await openApproveWith('TRANSF-1');
  fireEvent.click(screen.getByText('Confirmar aprobación'));

  expect(await screen.findByText(/Esta referencia ya se usó en 2 solicitudes aprobadas:/)).toBeTruthy();
  const lines = screen.getAllByRole('listitem').map((li) => li.textContent);
  expect(lines).toEqual([
    `Tienda Dos · Pro anual · aprobada el ${formatDateTimeFull('2026-11-20T15:30:00')}`,
    `Tienda Tres · Básico mensual · aprobada el ${formatDateTimeFull('2026-10-02T09:00:00')}`,
  ]);
  expect(approvePlanRequestApi).not.toHaveBeenCalled();
  expect(screen.queryByText('Confirmar aprobación')).toBeNull();

  fireEvent.click(screen.getByText('Aprobar de todos modos'));
  await waitFor(() => expect(approvePlanRequestApi).toHaveBeenCalledWith(1, 'TRANSF-1'));
  expect(approvePlanRequestApi).toHaveBeenCalledTimes(1);
  expect(getReferenceMatchesApi).toHaveBeenCalledTimes(1);
  await waitFor(() => expect(screen.queryByText('Aprobar de todos modos')).toBeNull());
});

it('clears the warning when the reference is edited and looks it up again', async () => {
  getReferenceMatchesApi.mockResolvedValueOnce([match()]);
  approvePlanRequestApi.mockResolvedValue({});
  render(<PlanRequestsBento />);
  await openApproveWith('TRANSF-1');
  fireEvent.click(screen.getByText('Confirmar aprobación'));
  expect(await screen.findByText(/Esta referencia ya se usó en 1 solicitud aprobada:/)).toBeTruthy();

  fireEvent.change(screen.getByLabelText('Referencia del pago'), { target: { value: 'TRANSF-2' } });
  expect(screen.queryByText(/ya se usó/)).toBeNull();
  expect(screen.getByText('Confirmar aprobación')).toBeTruthy();
  expect(screen.queryByText('Aprobar de todos modos')).toBeNull();

  fireEvent.click(screen.getByText('Confirmar aprobación'));
  await waitFor(() => expect(approvePlanRequestApi).toHaveBeenCalledWith(1, 'TRANSF-2'));
  expect(getReferenceMatchesApi).toHaveBeenCalledTimes(2);
  expect(getReferenceMatchesApi).toHaveBeenLastCalledWith('TRANSF-2');
});

it('does not warn again after cancelling and reopening the approve modal', async () => {
  getReferenceMatchesApi.mockResolvedValueOnce([match()]);
  render(<PlanRequestsBento />);
  await openApproveWith('TRANSF-1');
  fireEvent.click(screen.getByText('Confirmar aprobación'));
  await screen.findByText(/ya se usó/);

  fireEvent.click(screen.getByText('Cancelar'));
  await waitFor(() => expect(screen.queryByText(/ya se usó/)).toBeNull());
  fireEvent.click(screen.getByText('Aprobar'));
  expect((await screen.findByLabelText('Referencia del pago')).value).toBe('');
  expect(screen.queryByText(/ya se usó/)).toBeNull();
  expect(screen.getByText('Confirmar aprobación')).toBeTruthy();
  expect(approvePlanRequestApi).not.toHaveBeenCalled();
});

it('shows the lookup error inside the modal and does not approve', async () => {
  getReferenceMatchesApi.mockRejectedValue(new Error('No se pudo consultar la referencia'));
  render(<PlanRequestsBento />);
  await openApproveWith('TRANSF-1');
  fireEvent.click(screen.getByText('Confirmar aprobación'));

  expect(await screen.findByText('No se pudo consultar la referencia')).toBeTruthy();
  expect(approvePlanRequestApi).not.toHaveBeenCalled();
  expect(screen.getByText('Confirmar aprobación')).toBeTruthy();
  expect(screen.queryByText(/ya se usó/)).toBeNull();
});

it('rejecting never looks the reference up', async () => {
  rejectPlanRequestApi.mockResolvedValue({});
  render(<PlanRequestsBento />);
  fireEvent.click(await screen.findByText('Rechazar'));
  fireEvent.change(await screen.findByLabelText('Motivo'), { target: { value: 'No llegó' } });
  fireEvent.click(screen.getByText('Confirmar rechazo'));
  await waitFor(() => expect(rejectPlanRequestApi).toHaveBeenCalledWith(1, 'No llegó'));
  expect(getReferenceMatchesApi).not.toHaveBeenCalled();
});

it('requires a reason before rejecting, then rejects', async () => {
  rejectPlanRequestApi.mockResolvedValue({});
  render(<PlanRequestsBento />);
  fireEvent.click(await screen.findByText('Rechazar'));
  const confirmButton = await screen.findByText('Confirmar rechazo');
  expect(confirmButton.closest('button').disabled).toBe(true);
  fireEvent.change(screen.getByLabelText('Motivo'), { target: { value: 'No se recibió el pago' } });
  fireEvent.click(confirmButton);
  await waitFor(() => expect(rejectPlanRequestApi).toHaveBeenCalledWith(1, 'No se recibió el pago'));
  await waitFor(() => expect(screen.queryByText('Confirmar rechazo')).toBeNull());
});

it('shows the load error', async () => {
  getPlanRequestsApi.mockRejectedValue(new Error('Sin acceso'));
  render(<PlanRequestsBento />);
  expect(await screen.findByText('Sin acceso')).toBeTruthy();
});
