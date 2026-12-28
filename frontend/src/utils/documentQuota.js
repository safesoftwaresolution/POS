import { formatNumber, formatLongDate } from './format';

/**
 * The POS can offer an electronic invoice only when the store's invoicing is active and its plan still has
 * documents this year (the backend sends `documentQuotaExhausted` only for PRODUCTION; it blocks emission too).
 */
export function canIssueElectronicInvoice(summary) {
  return Boolean(summary?.active) && !summary?.documentQuotaExhausted;
}

/**
 * Why the plan does not let the POS issue an electronic invoice, as `{ title, detail }`; null when it does. A plan
 * without electronic invoicing has nothing that "ran out", so it gets its own message.
 */
export function documentQuotaBlockNote(summary) {
  if (!summary?.documentQuotaExhausted) return null;
  if (summary.invoicingNotIncluded) {
    return {
      title: 'El plan no incluye facturación electrónica',
      detail: 'La venta se registra con su comprobante normal.',
    };
  }
  return {
    title: 'Se agotaron las facturas electrónicas del plan',
    detail: 'El plan ya usó sus documentos de este año. La venta se registra con su comprobante normal.',
  };
}

/** One line for the POS when documents are limited: how many are left this year. Null when there is no limit. */
export function documentsRemainingLabel(summary) {
  const remaining = summary?.documentsRemaining;
  if (remaining === null || remaining === undefined) return null;
  return remaining === 1
    ? 'Queda 1 factura electrónica en el plan este año.'
    : `Quedan ${formatNumber(remaining)} facturas electrónicas en el plan este año.`;
}

/**
 * Usage of the yearly document quota, ready to show: `{ title, detail, percent, tone }`.
 * `percent` is null when there is no limit; `tone` is 'danger' when used up and 'warning' from 80 %.
 */
export function documentQuotaUsage(quota) {
  if (!quota) return null;
  const used = quota.usedDocuments ?? 0;
  if (quota.unlimited) {
    return {
      title: `${formatNumber(used)} facturas electrónicas este año`,
      detail: 'Tu plan no tiene límite de documentos.',
      percent: null,
      tone: 'neutral',
    };
  }
  const total = (quota.includedDocuments ?? 0) + (quota.extraDocuments ?? 0);
  const percent = total > 0 ? Math.min(100, Math.round((used / total) * 100)) : 100;
  const exhausted = (quota.remainingDocuments ?? 0) <= 0;
  let tone = 'neutral';
  if (exhausted) tone = 'danger';
  else if (percent >= 80) tone = 'warning';
  const extra = quota.extraDocuments > 0 ? ` (${formatNumber(quota.extraDocuments)} extra)` : '';
  const period = quota.periodEnd ? ` El cupo se renueva el ${formatLongDate(quota.periodEnd)}.` : '';
  let detail;
  if (!quota.billingIncluded && total === 0) {
    detail = 'Tu plan no incluye facturación electrónica.';
  } else if (exhausted) {
    detail = `Se agotaron los documentos del año: no se pueden emitir facturas electrónicas.${period}`;
  } else {
    detail = `Quedan ${formatNumber(quota.remainingDocuments)}.${period}`;
  }
  return {
    title: `${formatNumber(used)} de ${formatNumber(total)} facturas electrónicas usadas${extra}`,
    detail,
    percent,
    tone,
  };
}
