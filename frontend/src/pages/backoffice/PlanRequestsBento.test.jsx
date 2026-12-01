import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import PlanRequestsBento from './PlanRequestsBento';
import { formatDateTimeFull } from '../../utils/format';
import {
  approvePlanRequestApi, getPlanRequestsApi, getReferenceMatchesApi, rejectPlanRequestApi,
} from '../../services/backoffice/subscriptionsApi';

vi.mock('../../services/backoffice/subscriptionsApi', () => ({
  getPlanRequestsApi: vi.fn(), approvePlanRequestApi: vi.fn(), rejectPlanRequestApi: vi.fn(), getReferenceMatchesApi: vi.fn(),
}));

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
});
afterEach(cleanup);

it('lists the pending requests by default', async () => {
  render(<PlanRequestsBento />);
  expect(await screen.findByText('Tienda Uno')).toBeTruthy();
  expect(getPlanRequestsApi).toHaveBeenCalledWith('PENDING', 0);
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

it('shows an empty message when there are no requests', async () => {
  getPlanRequestsApi.mockResolvedValue(page([]));
  render(<PlanRequestsBento />);
  expect(await screen.findByText('No hay solicitudes')).toBeTruthy();
});

it('reloads with the chosen status and goes back to the first page', async () => {
  render(<PlanRequestsBento />);
  await screen.findByText('Tienda Uno');
  fireEvent.change(screen.getByLabelText('Estado'), { target: { value: 'APPROVED' } });
  await waitFor(() => expect(getPlanRequestsApi).toHaveBeenLastCalledWith('APPROVED', 0));
  fireEvent.change(screen.getByLabelText('Estado'), { target: { value: 'ALL' } });
  await waitFor(() => expect(getPlanRequestsApi).toHaveBeenLastCalledWith('ALL', 0));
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
