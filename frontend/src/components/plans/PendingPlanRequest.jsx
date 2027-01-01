import React, { useState } from 'react';
import { CreditCard, Headset } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Button, Card } from '../ui';
import useModal from '../../hooks/useModal';
import { cancelPlanRequestApi, startPlanCheckoutApi } from '../../services/subscriptionsApi';
import { formatLongDate, money } from '../../utils/format';
import { billingCycleLabel } from '../../utils/subscriptionStatus';

/** The plan request still open: an online payment the person did not finish, or a request the team is handling. */
export default function PendingPlanRequest({ request, planName, onlineAvailable, onChanged }) {
  const { confirm } = useModal();
  const [busy, setBusy] = useState(null); // 'pay' | 'cancel'
  const [error, setError] = useState('');
  const online = request.paymentChannel === 'ONLINE';
  const Icon = online ? CreditCard : Headset;
  const summary = `Plan ${planName} ${billingCycleLabel(request.billingCycle).toLowerCase()} · ${money(request.amount)}`;

  const pay = async () => {
    setError('');
    setBusy('pay');
    try {
      const { checkoutUrl } = await startPlanCheckoutApi(request.id);
      window.location.assign(checkoutUrl);
    } catch (err) {
      setError(err.message || 'No se pudo iniciar el pago.');
      setBusy(null);
    }
  };

  const cancel = async () => {
    const ok = await confirm(
      online
        ? 'Podrás elegir otro plan u otra forma de pago. Si ya pagaste, no canceles: espera a que se confirme el pago.'
        : 'La solicitud se cancelará y podrás enviar otra cuando quieras.',
      online
        ? { title: '¿Cancelar este pago?', confirmText: 'Cancelar pago' }
        : { title: '¿Cancelar la solicitud?', confirmText: 'Cancelar solicitud' },
    );
    if (!ok) return;
    setError('');
    setBusy('cancel');
    try {
      await cancelPlanRequestApi(request.id);
      onChanged();
    } catch (err) {
      setError(err.message || 'No se pudo cancelar la solicitud.');
      setBusy(null);
    }
  };

  return (
    <Card className="space-y-3 border-brand!" data-testid="pending-request">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-start gap-3 min-w-0">
          <Icon className="w-5 h-5 shrink-0 text-brand" aria-hidden="true" />
          <div className="space-y-0.5">
            <h2 className="text-sm font-extrabold text-ink">{online ? 'Tienes un pago sin terminar' : 'Solicitud enviada a soporte'}</h2>
            <p className="text-xs font-bold text-ink-soft">{summary}</p>
            <p className="text-xs font-medium text-ink-soft">
              {!online && `Enviada el ${formatLongDate(request.createdAt)}. Nuestro equipo te contactará para coordinar el pago.`}
              {online && onlineAvailable && 'Si ya pagaste, la confirmación puede tardar unos minutos.'}
              {online && !onlineAvailable && (
                <>El pago en línea no está disponible ahora. Escríbenos a <Link to="/support" className="underline text-ink">soporte</Link>.</>
              )}
            </p>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {onlineAvailable && (
            <Button variant={online ? 'brand' : 'outline'} onClick={pay} loading={busy === 'pay'} disabled={Boolean(busy)}>
              {online ? 'Continuar con el pago' : 'Prefiero pagar en línea'}
            </Button>
          )}
          <Button variant="soft" onClick={cancel} loading={busy === 'cancel'} disabled={Boolean(busy)}>
            {online ? 'Cancelar pago' : 'Cancelar solicitud'}
          </Button>
        </div>
      </div>
      {error && <p role="alert" className="text-xs font-semibold text-red-500">{error}</p>}
    </Card>
  );
}
