import { fetchApi } from '../http';

/** Online payments that were charged, or may have been, without activating a plan; newest first. */
export async function getPaymentIssuesApi() {
  return await fetchApi('/backoffice/payments/issues');
}
