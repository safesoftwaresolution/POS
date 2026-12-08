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

it('uses the exact message for each status', () => {
  expect(planPaymentMessage({ status: 'APPROVED' })).toEqual({ tone: 'success', text: 'Pago aprobado. Tu plan quedó activo.' });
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
