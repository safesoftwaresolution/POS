import React from 'react';
import { AlertTriangle } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import { getPaymentIssuesApi } from '../../services/backoffice/paymentsApi';
import { Badge, Card } from '../ui';
import { formatDateTimeFull, money } from '../../utils/format';
import { planRequestStatusLabel } from '../../utils/subscriptionStatus';

function reasonText({ reason, requestStatus }) {
  switch (reason) {
    case 'AMOUNT_MISMATCH': return 'El monto o la moneda no coinciden con la solicitud';
    case 'REQUEST_MISSING': return 'La solicitud ya no existe';
    case 'APPROVED_BY_ANOTHER_PAYMENT': return 'La solicitud ya se había aprobado con otro pago';
    default: return `La solicitud no está aprobada (${planRequestStatusLabel(requestStatus)})`;
  }
}

/** Online payments that activated no plan and need a manual review; renders nothing when there are none. */
export default function PaymentIssues() {
  const { data: issues, error } = useLoad(getPaymentIssuesApi, [], { initial: [] });

  if (error) {
    return (
      <p className="text-xs font-semibold text-red-500">{`No se pudieron consultar los pagos en línea por revisar: ${error}`}</p>
    );
  }
  if (!issues?.length) return null;

  return (
    <Card className="space-y-4">
      <div className="space-y-1">
        <h2 className="flex items-center gap-2 text-sm font-extrabold text-ink">
          <AlertTriangle className="w-4 h-4 shrink-0 text-amber-500" />
          {`Pagos en línea por revisar (${issues.length})`}
        </h2>
        <p className="text-xs font-medium text-ink-soft">
          Estos pagos no activaron ningún plan. Busca la transacción en el panel de Wompi y reembólsala si se cobró.
        </p>
      </div>
      <div className="md:overflow-x-auto md:-mx-2">
        <table className="table-cards w-full text-xs md:min-w-[860px]">
          <thead>
            <tr className="text-left text-[10px] font-extrabold text-ink-muted uppercase">
              <th className="px-2 py-2">Local</th>
              <th className="px-2 py-2">Monto solicitado</th>
              <th className="px-2 py-2">Fecha</th>
              <th className="px-2 py-2">Motivo</th>
              <th className="px-2 py-2">Referencia</th>
              <th className="px-2 py-2">Transacción</th>
            </tr>
          </thead>
          <tbody>
            {issues.map((issue) => (
              <tr key={issue.reference} className="border-t border-line">
                <td data-label="" className="px-2 py-3 font-extrabold text-ink">{issue.storeName}</td>
                <td data-label="Monto solicitado" className="px-2 py-3 font-bold text-ink tabular-nums">{money(issue.amount)}</td>
                <td data-label="Fecha" className="px-2 py-3 text-ink-soft">{formatDateTimeFull(issue.finalizedAt)}</td>
                <td data-label="Motivo" className="px-2 py-3 text-ink-soft">{reasonText(issue)}</td>
                <td data-label="Referencia" className="px-2 py-3 text-ink-soft break-all">
                  <span>{issue.reference}</span>
                  {issue.environment === 'SANDBOX' && <Badge className="ml-2">Prueba</Badge>}
                </td>
                <td data-label="Transacción" className="px-2 py-3 text-ink-soft break-all">{issue.transactionId}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  );
}
