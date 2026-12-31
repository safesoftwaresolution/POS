import { describe, expect, it } from 'vitest';
import { canIssueElectronicInvoice, documentQuotaBlockNote, documentQuotaUsage, documentsRemainingLabel } from './documentQuota';

const quota = (overrides = {}) => ({
  unlimited: false,
  billingIncluded: true,
  includedDocuments: 300,
  extraDocuments: 0,
  usedDocuments: 0,
  remainingDocuments: 300,
  periodEnd: null,
  ...overrides,
});

describe('canIssueElectronicInvoice', () => {
  it('needs active invoicing with documents left', () => {
    expect(canIssueElectronicInvoice({ active: true, documentQuotaExhausted: false })).toBe(true);
    expect(canIssueElectronicInvoice({ active: true })).toBe(true);
    expect(canIssueElectronicInvoice({ active: true, documentQuotaExhausted: true })).toBe(false);
    expect(canIssueElectronicInvoice({ active: false, documentQuotaExhausted: false })).toBe(false);
    expect(canIssueElectronicInvoice(null)).toBe(false);
  });
});

describe('documentQuotaBlockNote', () => {
  it('says the documents ran out when the plan includes invoicing', () => {
    expect(documentQuotaBlockNote({ documentQuotaExhausted: true, invoicingNotIncluded: false })).toEqual({
      title: 'Se agotaron las facturas electrónicas del plan',
      detail: 'El plan ya usó sus documentos de este año. La venta se registra con su comprobante normal.',
    });
  });

  it('says the plan does not include invoicing', () => {
    expect(documentQuotaBlockNote({ documentQuotaExhausted: true, invoicingNotIncluded: true })).toEqual({
      title: 'El plan no incluye facturación electrónica',
      detail: 'La venta se registra con su comprobante normal.',
    });
  });

  it('is null while an invoice can be issued', () => {
    expect(documentQuotaBlockNote({ documentQuotaExhausted: false })).toBeNull();
    expect(documentQuotaBlockNote(null)).toBeNull();
  });
});

describe('documentsRemainingLabel', () => {
  it('says how many are left only when there is a limit', () => {
    expect(documentsRemainingLabel({ documentsRemaining: 1500 })).toBe('Quedan 1.500 facturas electrónicas en el plan este año.');
    expect(documentsRemainingLabel({ documentsRemaining: 1 })).toBe('Queda 1 factura electrónica en el plan este año.');
    expect(documentsRemainingLabel({ documentsRemaining: 0 })).toBe('Quedan 0 facturas electrónicas en el plan este año.');
    expect(documentsRemainingLabel({ documentsRemaining: null })).toBeNull();
    expect(documentsRemainingLabel(null)).toBeNull();
  });
});

describe('documentQuotaUsage', () => {
  it('counts the included and the extra documents', () => {
    const usage = documentQuotaUsage(quota({ extraDocuments: 60, usedDocuments: 90, remainingDocuments: 270 }));
    expect(usage.title).toBe('90 de 360 facturas electrónicas usadas (60 extra)');
    expect(usage.detail).toBe('Quedan 270.');
    expect(usage.percent).toBe(25);
    expect(usage.tone).toBe('neutral');
  });

  it('warns from 80 % and marks a used-up quota', () => {
    expect(documentQuotaUsage(quota({ usedDocuments: 240, remainingDocuments: 60 })).tone).toBe('warning');
    const used = documentQuotaUsage(quota({ usedDocuments: 300, remainingDocuments: 0 }));
    expect(used.tone).toBe('danger');
    expect(used.percent).toBe(100);
    expect(used.detail.startsWith('Se agotaron los documentos del año')).toBe(true);
  });

  it('says when the quota renews', () => {
    const usage = documentQuotaUsage(quota({ usedDocuments: 1, remainingDocuments: 299, periodEnd: '2027-03-01T08:00:00' }));
    expect(usage.detail).toMatch(/^Quedan 299\. El cupo se renueva el /);
  });

  it('has no percent when the plan has no limit', () => {
    const usage = documentQuotaUsage(quota({ unlimited: true, includedDocuments: null, remainingDocuments: null, usedDocuments: 12 }));
    expect(usage.percent).toBeNull();
    expect(usage.title).toBe('12 facturas electrónicas este año');
  });

  it('explains a plan without electronic invoicing', () => {
    const usage = documentQuotaUsage(quota({ billingIncluded: false, includedDocuments: 0, remainingDocuments: 0 }));
    expect(usage.detail).toBe('Tu plan no incluye facturación electrónica.');
    expect(usage.tone).toBe('danger');
  });

  it('is null without a quota', () => {
    expect(documentQuotaUsage(null)).toBeNull();
  });
});
