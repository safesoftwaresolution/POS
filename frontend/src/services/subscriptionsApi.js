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

export async function cancelPlanRequestApi(id) {
  return await fetchApi(`/subscriptions/me/requests/${id}`, { method: 'DELETE' });
}
