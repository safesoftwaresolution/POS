import { beforeEach, expect, it, vi } from 'vitest';
import {
  cancelPlanRequestApi, createPlanRequestApi, getMySubscriptionApi, startPlanCheckoutApi, syncPlanPaymentApi,
} from './subscriptionsApi';
import {
  approvePlanRequestApi, getPlanRequestsApi, rejectPlanRequestApi, setStoreSubscriptionApi,
} from './backoffice/subscriptionsApi';
import { fetchApi } from './http';

vi.mock('./http', () => ({ fetchApi: vi.fn() }));

beforeEach(() => vi.clearAllMocks());

it('resolves null when the store has no subscription (404)', async () => {
  fetchApi.mockRejectedValue(Object.assign(new Error('x'), { status: 404 }));
  expect(await getMySubscriptionApi()).toBeNull();
  expect(fetchApi).toHaveBeenCalledWith('/subscriptions/me');
});

it('rethrows other errors from the subscription lookup', async () => {
  fetchApi.mockRejectedValue(Object.assign(new Error('boom'), { status: 500 }));
  await expect(getMySubscriptionApi()).rejects.toThrow('boom');
});

it('creates and cancels plan requests with the contract paths and bodies', async () => {
  fetchApi.mockResolvedValue(true);
  await createPlanRequestApi({ planCode: 'PRO', billingCycle: 'YEARLY' });
  expect(fetchApi).toHaveBeenLastCalledWith('/subscriptions/me/requests', {
    method: 'POST', body: JSON.stringify({ planCode: 'PRO', billingCycle: 'YEARLY' }),
  });
  await cancelPlanRequestApi(7);
  expect(fetchApi).toHaveBeenLastCalledWith('/subscriptions/me/requests/7', { method: 'DELETE' });
});

it('starts the checkout and syncs a payment with the contract paths and bodies', async () => {
  fetchApi.mockResolvedValue({});
  await startPlanCheckoutApi(7);
  expect(fetchApi).toHaveBeenLastCalledWith('/subscriptions/me/requests/7/checkout', { method: 'POST' });
  await syncPlanPaymentApi('1234-5-6');
  expect(fetchApi).toHaveBeenLastCalledWith('/subscriptions/me/payments/sync', {
    method: 'POST', body: JSON.stringify({ transactionId: '1234-5-6' }),
  });
});

it('lists back office requests, omitting the status for ALL', async () => {
  fetchApi.mockResolvedValue({ content: [] });
  await getPlanRequestsApi();
  expect(fetchApi).toHaveBeenLastCalledWith('/backoffice/plan-requests?page=0&size=20&status=PENDING');
  await getPlanRequestsApi('ALL', 2, 10);
  expect(fetchApi).toHaveBeenLastCalledWith('/backoffice/plan-requests?page=2&size=10');
  await getPlanRequestsApi('PENDING', 0, 20, 'SUPPORT');
  expect(fetchApi).toHaveBeenLastCalledWith('/backoffice/plan-requests?page=0&size=20&status=PENDING&channel=SUPPORT');
});

it('approves, rejects and sets a store period with the contract bodies', async () => {
  fetchApi.mockResolvedValue({});
  await approvePlanRequestApi(3, 'REF-1');
  expect(fetchApi).toHaveBeenLastCalledWith('/backoffice/plan-requests/3/approve', {
    method: 'POST', body: JSON.stringify({ paymentReference: 'REF-1' }),
  });
  await rejectPlanRequestApi(3, 'sin pago');
  expect(fetchApi).toHaveBeenLastCalledWith('/backoffice/plan-requests/3/reject', {
    method: 'POST', body: JSON.stringify({ reason: 'sin pago' }),
  });
  await setStoreSubscriptionApi(9, { currentPeriodEnd: null, reason: 'cortesía' });
  expect(fetchApi).toHaveBeenLastCalledWith('/backoffice/stores/9/subscription', {
    method: 'PUT', body: JSON.stringify({ currentPeriodEnd: null, reason: 'cortesía' }),
  });
});
