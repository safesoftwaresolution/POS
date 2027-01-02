import { fetchApi } from '../http';

/** `channel`: 'SUPPORT' or 'ONLINE'; without it, both. */
export async function getPlanRequestsApi(status = 'PENDING', page = 0, size = 20, channel) {
  const params = new URLSearchParams({ page, size });
  if (status && status !== 'ALL') params.append('status', status);
  if (channel) params.append('channel', channel);
  return await fetchApi(`/backoffice/plan-requests?${params.toString()}`);
}

export async function approvePlanRequestApi(id, paymentReference) {
  return await fetchApi(`/backoffice/plan-requests/${id}/approve`, {
    method: 'POST',
    body: JSON.stringify({ paymentReference }),
  });
}

/** APPROVED requests that already used this payment reference (any case, spaces ignored); [] when it is new. */
export async function getReferenceMatchesApi(reference) {
  return await fetchApi(`/backoffice/plan-requests/reference-matches?reference=${encodeURIComponent(String(reference).trim())}`);
}

export async function rejectPlanRequestApi(id, reason) {
  return await fetchApi(`/backoffice/plan-requests/${id}/reject`, {
    method: 'POST',
    body: JSON.stringify({ reason }),
  });
}

/** Every subscription with its pending request, the earliest end first. */
export async function getSubscriptionsApi() {
  return await fetchApi('/backoffice/subscriptions');
}

export async function getStoreSubscriptionApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/subscription`);
}

/** `currentPeriodEnd` is 'YYYY-MM-DD' (paid until that day) or null (courtesy, no expiry). */
export async function setStoreSubscriptionApi(storeId, { currentPeriodEnd, reason }) {
  return await fetchApi(`/backoffice/stores/${storeId}/subscription`, {
    method: 'PUT',
    body: JSON.stringify({ currentPeriodEnd, reason }),
  });
}
