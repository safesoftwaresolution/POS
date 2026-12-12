import { fetchApi } from './http';

/** The store's switch and every promotion: `{ enabled, promotions }` (ADMINISTRATOR). */
export async function getPromotionsApi() {
  return await fetchApi('/promotions');
}

/** What the POS offers: `{ enabled, promotions }`, with no promotions while the switch is off. */
export async function getPosPromotionsApi() {
  return await fetchApi('/promotions/pos');
}

export async function createPromotionApi(promotion) {
  return await fetchApi('/promotions', {
    method: 'POST',
    body: JSON.stringify(promotion),
  });
}

export async function updatePromotionApi(id, promotion) {
  return await fetchApi(`/promotions/${id}`, {
    method: 'PUT',
    body: JSON.stringify(promotion),
  });
}

export async function deletePromotionApi(id) {
  return await fetchApi(`/promotions/${id}`, { method: 'DELETE' });
}

export async function setPromotionsEnabledApi(enabled) {
  return await fetchApi('/promotions/enabled', {
    method: 'PATCH',
    body: JSON.stringify({ enabled }),
  });
}
