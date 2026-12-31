import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { syncPlanPaymentApi } from '../services/subscriptionsApi';
import { planPaymentMessage, SYNC_INTERVAL_MS, SYNC_MAX_ATTEMPTS } from '../utils/planPayment';

/**
 * Handles the return from the Wompi checkout (`/plan?id=<transactionId>`): asks the backend for the payment state,
 * repeating every 3 s while it is PENDING (up to 20 attempts), then calls `onDone` (reload the page data) and removes
 * `id` from the URL replacing the history entry. Returns `{ checking, notice }` where `notice` is `{ tone, text }`.
 * Timers are cleared on unmount.
 */
export default function usePlanPaymentReturn(onDone) {
  const [searchParams, setSearchParams] = useSearchParams();
  const transactionId = searchParams.get('id');
  const [notice, setNotice] = useState(null);
  const [checking, setChecking] = useState(false);
  const onDoneRef = useRef(onDone);

  useEffect(() => { onDoneRef.current = onDone; }, [onDone]);

  useEffect(() => {
    if (!transactionId) return undefined;
    const run = { cancelled: false, timer: null };

    const finish = (result) => {
      setChecking(false);
      setNotice(result);
      onDoneRef.current?.();
      setSearchParams((prev) => {
        const next = new URLSearchParams(prev);
        next.delete('id');
        return next;
      }, { replace: true });
    };

    const check = async (attempt) => {
      try {
        const result = await syncPlanPaymentApi(transactionId);
        if (run.cancelled) return;
        if (result?.status === 'PENDING' && attempt < SYNC_MAX_ATTEMPTS) {
          run.timer = setTimeout(() => check(attempt + 1), SYNC_INTERVAL_MS);
          return;
        }
        finish(planPaymentMessage(result));
      } catch (err) {
        if (run.cancelled) return;
        finish({ tone: 'error', text: err?.message || 'No se pudo consultar el pago.' });
      }
    };

    Promise.resolve().then(() => { if (!run.cancelled) setChecking(true); });
    check(1);
    return () => {
      run.cancelled = true;
      clearTimeout(run.timer);
    };
  }, [transactionId, setSearchParams]);

  return { checking, notice };
}
