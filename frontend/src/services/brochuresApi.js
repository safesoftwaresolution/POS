import { fetchApi, uploadFileApi } from './http';

// Catálogo / brochure del local (solo ADMINISTRATOR). Los archivos se guardan en R2; el backend aplica el tope de 10.
export async function listBrochuresApi() {
  const data = await fetchApi('/brochures');
  return Array.isArray(data) ? data : [];
}

export async function uploadBrochureApi(file, title) {
  const form = new FormData();
  form.append('file', file);
  if (title) form.append('title', title);
  return await uploadFileApi('/brochures', form);
}

// `ids` son todos los archivos del local, en el orden que deben mostrarse.
export async function reorderBrochuresApi(ids) {
  return await fetchApi('/brochures/order', { method: 'PUT', body: JSON.stringify({ ids }) });
}

export async function deleteBrochureApi(id) {
  return await fetchApi(`/brochures/${id}`, { method: 'DELETE' });
}

export async function getBrochureLinkApi() {
  return await fetchApi('/brochures/link');
}

export async function regenerateBrochureLinkApi() {
  return await fetchApi('/brochures/link/regenerate', { method: 'POST' });
}
