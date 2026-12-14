import { fetchApi } from '../http';

export async function listBackofficeBillingByStatusApi(status) {
  return await fetchApi(`/backoffice/billing?status=${status}`);
}

export async function getBackofficeStoreBillingApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing`);
}

/** Avance del asistente de habilitación del local (solo lectura). */
export async function getStoreBillingSetupApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing/setup`);
}

export async function updateBackofficeBillingCompanyIdApi(storeId, environment, companyId) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing/company-id?environment=${environment}`, {
    method: 'PUT',
    body: JSON.stringify({ companyId }),
  });
}

export async function testBackofficeBillingConnectionApi(storeId, environment) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing/test-connection?environment=${environment}`, {
    method: 'POST',
  });
}

export async function switchBackofficeBillingEnvironmentApi(storeId, environment) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing/environment?environment=${environment}`, {
    method: 'PATCH',
  });
}

/** Cupo anual de facturas electrónicas del plan del local (compartido con sus sucursales). */
export async function getBackofficeDocumentQuotaApi(storeId) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing/document-quota`);
}

/** Suma documentos extra al año del cupo en curso del local, con un motivo obligatorio. */
export async function grantBackofficeDocumentsApi(storeId, documents, reason) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing/document-quota/grants`, {
    method: 'POST',
    body: JSON.stringify({ documents, reason }),
  });
}

export async function transitionBackofficeBillingStatusApi(storeId, status, reason = null) {
  return await fetchApi(`/backoffice/stores/${storeId}/billing/transition`, {
    method: 'POST',
    body: JSON.stringify({ status, reason }),
  });
}
