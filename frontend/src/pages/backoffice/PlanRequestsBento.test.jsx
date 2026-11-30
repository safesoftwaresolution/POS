import React from 'react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import PlanRequestsBento from './PlanRequestsBento';
import {
  approvePlanRequestApi, getPlanRequestsApi, rejectPlanRequestApi,
} from '../../services/backoffice/subscriptionsApi';

vi.mock('../../services/backoffice/subscriptionsApi', () => ({
  getPlanRequestsApi: vi.fn(), approvePlanRequestApi: vi.fn(), rejectPlanRequestApi: vi.fn(),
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
