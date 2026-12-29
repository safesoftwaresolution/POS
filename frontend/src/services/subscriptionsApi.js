import { fetchApi } from './http';

/** Subscription of the current store; resolves null when the store has none (404) so callers can hide the UI. */
export async function getMySubscriptionApi() {
  try {
    return await fetchApi('/subscriptions/me');
  } catch (err) {
    if (err?.status === 404) return null;
    throw err;
  }
}

export async function createPlanRequestApi({ planCode, billingCycle }) {
  return await fetchApi('/subscriptions/me/requests', {
    method: 'POST',
    body: JSON.stringify({ planCode, billingCycle }),
  });
}

/** Pays a plan online in one step (request + Wompi checkout): resolves the same as `startPlanCheckoutApi`. */
export async function payPlanOnlineApi({ planCode, billingCycle }) {
  return await fetchApi('/subscriptions/me/checkout', {
    method: 'POST',
    body: JSON.stringify({ planCode, billingCycle }),
  });
}

/** Starts the Wompi checkout of a pending request: resolves `{ reference, checkoutUrl, amountInCents, currency }`. */
export async function startPlanCheckoutApi(requestId) {
  return await fetchApi(`/subscriptions/me/requests/${requestId}/checkout`, { method: 'POST' });
}

/** Asks the backend to check a Wompi transaction: resolves `{ reference, status, statusMessage, planRequestStatus, paymentApplied }`. */
export async function syncPlanPaymentApi(transactionId) {
  return await fetchApi('/subscriptions/me/payments/sync', {
    method: 'POST',
    body: JSON.stringify({ transactionId }),
  });
}

export async function cancelPlanRequestApi(id) {
  return await fetchApi(`/subscriptions/me/requests/${id}`, { method: 'DELETE' });
}
