import React, { useState } from 'react';
import { ClipboardCheck } from 'lucide-react';
import useLoad from '../../hooks/useLoad';
import { Badge, Button, EmptyState, Field, Modal, inputClass } from '../ui';
import Pager from '../ui/Pager';
import {
  approveSaleCorrectionApi, getSaleCorrectionsApi, rejectSaleCorrectionApi,
} from '../../services/salesApi';
import { formatDateTime, money, paymentLabel } from '../../utils/format';
import { CORRECTION_STATUS, correctionLabel } from '../../constants/saleCorrections';
import CorrectionValueField from './CorrectionValueField';
import { toItemCommands, toLines, validLines } from '../../utils/correctionLines';

const PAGE_SIZE = 20;
const EMPTY_PAGE = { content: [], totalElements: 0, totalPages: 0 };

const linesText = (lines) => lines.map((l) => `${l.quantity}${l.soldByWeight ? ' g' : ' ×'} ${l.name}`).join(', ');

const requestedChange = (r) => {
  if (r.type === 'ITEMS') return `${linesText(r.currentItems)} → ${linesText(r.requestedItems)}`;
  if (r.type === 'PAYMENT_METHOD') return `${paymentLabel(r.currentPaymentMethod)} → ${paymentLabel(r.requestedPaymentMethod)}`;
  if (r.type === 'CUSTOMER') return `${r.currentCustomerName} → ${r.requestedCustomerName}`;
  return 'Anular la venta';
};

/** Administrator only: the review requests of the store, to adjust, approve or reject. */
export default function CorrectionsPanel() {
  const [status, setStatus] = useState('PENDING');
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState(null);

  const { data, loading, error, reload } = useLoad(
    () => getSaleCorrectionsApi({ status, page, size: PAGE_SIZE }),
    [status, page],
    { initial: EMPTY_PAGE, autoRefresh: true, errorMessage: 'No se pudieron cargar las solicitudes.' },
  );

  return (
    <div className="bento-card p-6 space-y-4">
      <div className="flex items-center justify-between gap-3">
        <span className="text-xs font-bold text-ink-soft">{data.totalElements} {data.totalElements === 1 ? 'solicitud' : 'solicitudes'}</span>
        <div className="w-44">
        <select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }} className={inputClass}>
          {Object.entries(CORRECTION_STATUS).map(([id, s]) => <option key={id} value={id}>{s.label}s</option>)}
          <option value="">Todas</option>
        </select>
        </div>
      </div>

      {error && <div className="p-3.5 rounded-2xl border border-red-200 bg-red-50 dark:bg-red-500/10 text-xs font-bold text-red-600">{error}</div>}

      {loading ? (
        <div className="py-12 text-center text-xs font-bold text-ink-muted">Cargando solicitudes...</div>
      ) : data.content.length === 0 ? (
        <EmptyState icon={ClipboardCheck} title="No hay solicitudes" description="Las ventas reportadas aparecen aquí" />
      ) : (
        <table className="table-cards w-full text-left text-xs">
          <thead>
            <tr className="border-b border-line text-ink-muted uppercase tracking-wider font-extrabold text-[10px]">
              <th className="py-3 px-3">Factura</th>
              <th className="py-3 px-3">Solicitó</th>
              <th className="py-3 px-3">Cambio</th>
              <th className="py-3 px-3">Motivo</th>
              <th className="py-3 px-3 text-right">Total</th>
              <th className="py-3 px-3 text-right">Estado</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {data.content.map((r) => (
              <tr key={r.id}>
                <td data-label="" className="py-3 px-3 font-black text-brand">{r.invoiceNumber}</td>
                <td data-label="Solicitó" className="py-3 px-3 text-ink-soft">{r.requestedBy}<br />{formatDateTime(r.requestedAt)}</td>
                <td data-label="Cambio" className="py-3 px-3 font-semibold text-ink">{correctionLabel(r.type)}<br /><span className="text-ink-soft">{r.status === 'APPROVED' ? '' : requestedChange(r)}</span></td>
                <td data-label="Motivo" className="py-3 px-3 text-ink-soft">{r.reason}</td>
                <td data-label="Total" className="py-3 px-3 text-right font-black text-ink tabular-nums">{money(r.saleTotal)}</td>
                <td data-label="Estado" className="py-3 px-3 text-right">
                  {r.status === 'PENDING'
                    ? <Button size="sm" onClick={() => setSelected(r)}>Revisar</Button>
                    : <Badge tone={CORRECTION_STATUS[r.status].tone}>{CORRECTION_STATUS[r.status].label}</Badge>}
                  {r.status === 'REJECTED' && (
                    <Button size="sm" variant="outline" className="ml-2" onClick={() => setSelected(r)}>Revisar de nuevo</Button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {data.totalPages > 1 && <Pager page={page} totalPages={data.totalPages} totalElements={data.totalElements} onChange={setPage} />}

      {selected && (
        <ReviewModal request={selected} onClose={() => setSelected(null)} onDone={() => { setSelected(null); reload(); }} />
      )}
    </div>
  );
}

function ReviewModal({ request, onClose, onDone }) {
  const [value, setValue] = useState(() => (request.type === 'ITEMS'
    ? toLines(request.requestedItems)
    : String(request.requestedPaymentMethod || request.requestedCustomerId || '')));
  const rejected = request.status === 'REJECTED';
  const incomplete = request.type === 'ITEMS' ? !validLines(value) : request.type !== 'VOID' && !value;
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState('');
  const [error, setError] = useState('');
  const sale = { paymentMethod: request.currentPaymentMethod, customerId: request.currentCustomerId };

  const review = async (action) => {
    setSaving(action);
    setError('');
    try {
      if (action === 'approve') {
        await approveSaleCorrectionApi(request.id, {
          paymentMethod: request.type === 'PAYMENT_METHOD' ? value : null,
          customerId: request.type === 'CUSTOMER' ? Number(value) : null,
          items: request.type === 'ITEMS' ? toItemCommands(value) : null,
          note: note.trim() || null,
        });
      } else {
        await rejectSaleCorrectionApi(request.id, { note: note.trim() || null });
      }
      onDone();
    } catch (err) {
      setError(err.message);
      setSaving('');
    }
  };

  return (
    <Modal
      title={`${correctionLabel(request.type)} · ${request.invoiceNumber}`}
      subtitle={`${request.requestedBy}: ${request.reason}`}
      onClose={onClose}
      dismissible={false}
      footer={(
        <>
          {rejected
            ? <Button variant="outline" disabled={Boolean(saving)} onClick={onClose}>Cerrar</Button>
            : <Button variant="outline" loading={saving === 'reject'} disabled={Boolean(saving)} onClick={() => review('reject')}>Rechazar</Button>}
          <Button loading={saving === 'approve'} disabled={Boolean(saving) || incomplete} onClick={() => review('approve')}>Aprobar y aplicar</Button>
        </>
      )}
    >
      <p className="text-xs font-semibold text-ink-soft">
        {request.currentCustomerName} · {paymentLabel(request.currentPaymentMethod)} · {money(request.saleTotal)}
      </p>
      {rejected && (
        <p className="text-xs font-bold text-ink-soft">
          Rechazada por {request.reviewedBy}{request.reviewNote ? `: ${request.reviewNote}` : ''}
        </p>
      )}
      <CorrectionValueField type={request.type} value={value} onChange={setValue} sale={sale}
        initialSearch={request.requestedCustomerName || ''} />
      <Field label="Nota (opcional)">
        <input value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} className={inputClass} />
      </Field>
      {error && <p className="text-xs font-bold text-red-600">{error}</p>}
    </Modal>
  );
}
