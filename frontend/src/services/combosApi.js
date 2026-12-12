import { fetchApi } from './http';

/** Every combo of the store, active or not (ADMINISTRATOR). */
export async function getCombosApi() {
  return await fetchApi('/combos');
}

/** Combos the POS can sell right now: active, with every product and pack active. */
export async function getPosCombosApi() {
  return await fetchApi('/combos/pos');
}

export async function createComboApi(combo) {
  return await fetchApi('/combos', {
    method: 'POST',
    body: JSON.stringify(combo),
  });
}

export async function updateComboApi(id, combo) {
  return await fetchApi(`/combos/${id}`, {
    method: 'PUT',
    body: JSON.stringify(combo),
  });
}

export async function changeComboStatusApi(id, active) {
  return await fetchApi(`/combos/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ active }),
  });
}
