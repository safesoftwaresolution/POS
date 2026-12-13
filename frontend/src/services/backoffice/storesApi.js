import { fetchApi, downloadFileApi } from '../http';

export async function getBackofficeMetricsApi() {
  return await fetchApi('/backoffice/metrics');
}

export async function getBackofficeStoresApi(status = '', q = '', page = 0, size = 20) {
  const params = new URLSearchParams({ page, size });
  if (status && status !== 'ALL') params.append('status', status);
  if (q) params.append('q', q);
  return await fetchApi(`/backoffice/stores?${params.toString()}`);
}

export async function getStoreStatusAuditApi(status = '', q = '', page = 0, size = 20) {
  const params = new URLSearchParams({ page, size });
  if (status && status !== 'ALL') params.append('status', status);
  if (q) params.append('q', q);
  return await fetchApi(`/backoffice/store-status-audit?${params.toString()}`);
}

export async function getBackofficeStoreApi(id) {
  return await fetchApi(`/backoffice/stores/${id}`);
}

export async function createBackofficeStoreApi(storeData) {
  return await fetchApi('/backoffice/stores', {
    method: 'POST',
    body: JSON.stringify(storeData),
  });
}

export async function updateBackofficeStoreApi(id, storeData) {
  return await fetchApi(`/backoffice/stores/${id}`, {
    method: 'PUT',
    body: JSON.stringify(storeData),
  });
}

export async function changeBackofficeStoreStatusApi(id, status) {
  return await fetchApi(`/backoffice/stores/${id}/status`, {
    method: 'PATCH',
    body: JSON.stringify({ status }),
  });
}

export async function getPlansApi() {
  return await fetchApi('/backoffice/plans');
}

// Reemplaza todo el contenido editable del plan (el código no cambia): nombre, usuarios adicionales, precios,
// documentos por año, facturación incluida y paquetes. `null` deja un precio o los documentos sin definir.
export async function updatePlanApi(code, plan) {
  return await fetchApi(`/backoffice/plans/${encodeURIComponent(code)}`, {
    method: 'PUT',
    body: JSON.stringify(plan),
  });
}

export async function getStorePlanUsageApi() {
  return await fetchApi('/backoffice/store-plan-usage');
}

export async function changeBackofficeStorePlanApi(id, planCode) {
  return await fetchApi(`/backoffice/stores/${id}/plan`, {
    method: 'PATCH',
    body: JSON.stringify({ planCode }),
  });
}

// confirmName: nombre exacto del local; el backend lo exige salvo para un rechazado que nunca operó.
export async function deleteBackofficeStoreApi(id, confirmName) {
  return await fetchApi(`/backoffice/stores/${id}`, {
    method: 'DELETE',
    ...(confirmName ? { body: JSON.stringify({ confirmName }) } : {}),
  });
}

export async function resetBackofficeStoreSalesApi(id, confirmName) {
  return await fetchApi(`/backoffice/stores/${id}/reset-sales`, {
    method: 'POST',
    body: JSON.stringify({ confirmName }),
  });
}

export async function verifyBackofficeStoreEmailApi(id) {
  return await fetchApi(`/backoffice/stores/${id}/verify-email`, {
    method: 'PATCH',
  });
}

export async function rejectBackofficeStoreApi(id, reason) {
  return await fetchApi(`/backoffice/stores/${id}/reject`, {
    method: 'PATCH',
    body: JSON.stringify({ reason }),
  });
}

export async function getBackofficeStoreDocumentsApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/documents`);
}

// El archivo vive en almacenamiento privado: solo se obtiene a través del backend, con la sesión.
export async function downloadBackofficeStoreDocumentApi(storeId, docId) {
  return await downloadFileApi(`/backoffice/stores/${storeId}/documents/${docId}/file`);
}

export async function reviewBackofficeStoreDocumentApi(storeId, docId, status, rejectionReason = null) {
  return await fetchApi(`/backoffice/stores/${storeId}/documents/${docId}`, {
    method: 'PATCH',
    body: JSON.stringify({ status, rejectionReason }),
  });
}

// Activación por tienda de la lectura de facturas (solo SUPER_ADMIN).
export async function getStoreInvoiceReadingApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/invoice-reading`);
}

export async function setStoreInvoiceReadingApi(storeId, enabled) {
  return await fetchApi(`/backoffice/stores/${storeId}/invoice-reading`, {
    method: 'PUT',
    body: JSON.stringify({ enabled }),
  });
}

export async function getStoreVoiceAssistantApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/voice-assistant`);
}

export async function setStoreVoiceAssistantApi(storeId, enabled) {
  return await fetchApi(`/backoffice/stores/${storeId}/voice-assistant`, {
    method: 'PUT',
    body: JSON.stringify({ enabled }),
  });
}

export async function getBackofficeStoreCategoriesApi() {
  return await fetchApi('/backoffice/store-categories');
}

export async function createBackofficeStoreCategoryApi(name, description = '', templates = ['RETAIL']) {
  return await fetchApi('/backoffice/store-categories', {
    method: 'POST',
    body: JSON.stringify({ name, description, templates }),
  });
}

export async function updateBackofficeStoreCategoryApi(id, name, description = '', templates = ['RETAIL']) {
  return await fetchApi(`/backoffice/store-categories/${id}`, {
    method: 'PUT',
    body: JSON.stringify({ name, description, templates }),
  });
}

export async function deleteBackofficeStoreCategoryApi(id) {
  return await fetchApi(`/backoffice/store-categories/${id}`, { method: 'DELETE' });
}

// Caja obligatoria por tienda: con ella, nadie vende sin abrir antes su turno de caja (solo SUPER_ADMIN).
export async function getStoreCashRegisterApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/cash-register`);
}

export async function setStoreCashRegisterApi(storeId, required) {
  return await fetchApi(`/backoffice/stores/${storeId}/cash-register`, {
    method: 'PUT',
    body: JSON.stringify({ required }),
  });
}
