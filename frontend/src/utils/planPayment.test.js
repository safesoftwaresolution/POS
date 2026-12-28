import { expect, it } from 'vitest';
import { planPaymentMessage } from './planPayment';

it('omits the reason when a failed payment has no statusMessage', () => {
  for (const status of ['DECLINED', 'VOIDED', 'ERROR']) {
    for (const statusMessage of [null, undefined, '', '   ']) {
      expect(planPaymentMessage({ status, statusMessage })).toEqual({
        tone: 'error', text: 'El pago no se aprobó. Puedes intentarlo de nuevo.',
      });
    }
  }
});

it('never announces an active plan for an approved payment that was not applied', () => {
  for (const planRequestStatus of ['APPROVED', 'CANCELED', 'REJECTED', null]) {
    expect(planPaymentMessage({ status: 'APPROVED', planRequestStatus, paymentApplied: false, reference: 'PLAN-5-abc' })).toEqual({
      tone: 'error',
      text: 'Recibimos tu pago, pero no pudimos aplicarlo a tu plan. Escríbenos a soporte con la referencia PLAN-5-abc.',
    });
  }
});

it('uses the exact message for each status', () => {
  expect(planPaymentMessage({ status: 'APPROVED', paymentApplied: true })).toEqual({ tone: 'success', text: 'Pago aprobado. Tu plan quedó activo.' });
  for (const status of ['DECLINED', 'VOIDED', 'ERROR']) {
    expect(planPaymentMessage({ status, statusMessage: 'Fondos insuficientes' })).toEqual({
      tone: 'error', text: 'El pago no se aprobó: Fondos insuficientes. Puedes intentarlo de nuevo.',
    });
  }
  expect(planPaymentMessage({ status: 'MISMATCH', reference: 'PLAN-5-abc' }).text)
    .toBe('No pudimos aplicar el pago. Escríbenos a soporte con la referencia PLAN-5-abc.');
  expect(planPaymentMessage({ status: 'PENDING' })).toEqual({
    tone: 'info', text: 'Tu pago está en proceso. Te avisaremos cuando Wompi lo confirme.',
  });
});
