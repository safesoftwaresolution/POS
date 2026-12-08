/** Messages the "Mi plan" page shows after returning from the Wompi checkout (`/plan?id=<transactionId>`). */
export const SYNC_INTERVAL_MS = 3000;
export const SYNC_MAX_ATTEMPTS = 20;

/**
 * Turns the answer of `POST /subscriptions/me/payments/sync` into `{ tone, text }`
 * (`tone`: 'success' | 'error' | 'info'). Called with a PENDING result only once the attempts are exhausted.
 */
export function planPaymentMessage(result) {
  switch (result?.status) {
    case 'APPROVED':
      return { tone: 'success', text: 'Pago aprobado. Tu plan quedó activo.' };
    case 'DECLINED':
    case 'VOIDED':
    case 'ERROR':
      return {
        tone: 'error',
        text: result.statusMessage?.trim()
          ? `El pago no se aprobó: ${result.statusMessage}. Puedes intentarlo de nuevo.`
          : 'El pago no se aprobó. Puedes intentarlo de nuevo.',
      };
    case 'MISMATCH':
      return { tone: 'error', text: `No pudimos aplicar el pago. Escríbenos a soporte con la referencia ${result.reference}.` };
    default:
      return { tone: 'info', text: 'Tu pago está en proceso. Te avisaremos cuando Wompi lo confirme.' };
  }
}
