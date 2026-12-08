import { fetchApi, uploadFileApi, downloadFileApi } from './http';

// Lectura de facturas desde fotos. Con la función apagada en el backend, estas rutas no existen (404).
export async function getPurchaseImportSettingsApi() {
  return await fetchApi('/purchase-imports/settings');
}

export async function savePurchaseImportSettingsApi(costIncludesTax) {
  return await fetchApi('/purchase-imports/settings', { method: 'PUT', body: JSON.stringify({ costIncludesTax }) });
}

function photosForm(photos) {
  const form = new FormData();
  photos.forEach((photo) => form.append('photos', photo));
  return form;
}

export async function readInvoiceApi(photos) {
  return await uploadFileApi('/purchase-imports/read', photosForm(photos));
}

export async function matchInvoiceApi(command) {
  return await fetchApi('/purchase-imports/match', { method: 'POST', body: JSON.stringify(command) });
}

// Costo por unidad de cada línea de la revisión. No guarda nada.
export async function previewInvoiceCostsApi(command) {
  return await fetchApi('/purchase-imports/costs', { method: 'POST', body: JSON.stringify(command) });
}

// `photos` deben ser exactamente los mismos archivos que se leyeron: el backend compara sus huellas.
export async function confirmInvoiceApi(command, photos, idempotencyKey) {
  const form = photosForm(photos);
  form.append('invoice', new Blob([JSON.stringify(command)], { type: 'application/json' }));
  return await uploadFileApi('/purchase-imports/confirm', form, { headers: { 'Idempotency-Key': idempotencyKey } });
}

// La auditoría sigue disponible aunque la lectura esté apagada.
export async function getPurchaseInvoicesApi(page = 0, size = 10) {
  return await fetchApi(`/purchase-invoices?page=${page}&size=${size}`);
}

export async function getPurchaseInvoiceApi(purchaseId) {
  return await fetchApi(`/purchase-invoices/${purchaseId}`);
}

export async function downloadPurchaseInvoicePhotoApi(purchaseId, position) {
  return await downloadFileApi(`/purchase-invoices/${purchaseId}/photos/${position}`);
}
