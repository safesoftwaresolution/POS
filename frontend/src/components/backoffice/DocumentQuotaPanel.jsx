import React, { useState } from 'react';
import { FileText, Plus } from 'lucide-react';
import { getBackofficeDocumentQuotaApi, grantBackofficeDocumentsApi } from '../../services/backoffice/billingApi';
import useLoad from '../../hooks/useLoad';
import { Button, Input } from '../ui';
import DocumentQuotaUsage from '../invoicing/DocumentQuotaUsage';
import { formatDateTime, formatNumber } from '../../utils/format';

/**
 * Back office view of a store's yearly document quota (shared by every store of its business) and the form that
 * grants extra documents for the current quota year. Invoices that were blocked are retried by the store by hand.
 */
export default function DocumentQuotaPanel({ storeId }) {
  const { data: loaded, loading, error } = useLoad(
    () => getBackofficeDocumentQuotaApi(storeId),
    [storeId],
    { initial: null, errorMessage: 'No pudimos consultar el cupo de documentos de este local.' },
  );
  const [granted, setGranted] = useState(null);
  const [documents, setDocuments] = useState('');
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [formError, setFormError] = useState('');
  const quota = granted ?? loaded;

  const canGrant = quota && !quota.unlimited && quota.periodStart;
  const documentsNumber = Number(documents);
  const valid = Number.isInteger(documentsNumber) && documentsNumber >= 1 && documentsNumber <= 100000
    && reason.trim().length > 0;

  const submit = async (e) => {
    e.preventDefault();
    if (!valid) return;
    setSaving(true);
    setFormError('');
    try {
      setGranted(await grantBackofficeDocumentsApi(storeId, documentsNumber, reason.trim()));
      setDocuments('');
      setReason('');
    } catch (err) {
      setFormError(err.message || 'No se pudieron asignar los documentos.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="p-4 bg-gray-50/60 dark:bg-white/5 rounded-2xl border border-line space-y-3">
      <h4 className="font-extrabold text-xs text-ink flex items-center gap-2">
        <FileText className="w-3.5 h-3.5 text-brand" /> Cupo de facturas electrónicas del plan
      </h4>
      {loading && !quota && <p className="text-[11px] text-ink-muted">Consultando el cupo...</p>}
      {error && !quota && <p className="text-[11px] font-semibold text-red-600 dark:text-red-400">{error}</p>}
      {quota && (
        <>
          <DocumentQuotaUsage quota={quota} />
          {!quota.periodStart && (
            <p className="text-[11px] text-ink-muted">
              El año del cupo empieza cuando la facturación electrónica del local se activa por primera vez.
            </p>
          )}
          {quota.grants?.length > 0 && (
            <ul className="space-y-1 text-[11px] text-ink-soft">
              {quota.grants.map((g) => (
                <li key={g.id}>
                  {`+${formatNumber(g.documents)} · ${g.reason} · ${g.grantedBy} · ${formatDateTime(g.createdAt)}`}
                </li>
              ))}
            </ul>
          )}
          {canGrant && (
            <form onSubmit={submit} className="grid grid-cols-1 sm:grid-cols-[110px_1fr_auto] gap-2 items-end">
              <Input
                label="Documentos"
                type="number"
                min={1}
                max={100000}
                inputMode="numeric"
                value={documents}
                onChange={(e) => setDocuments(e.target.value)}
              />
              <Input
                label="Motivo"
                maxLength={255}
                placeholder="Ej.: paquete de 60 pagado"
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
              <Button type="submit" size="sm" icon={Plus} loading={saving} disabled={!valid}>Asignar</Button>
            </form>
          )}
          {formError && <p className="text-[11px] font-semibold text-red-600 dark:text-red-400">{formError}</p>}
          {granted && (
            <p className="text-[11px] text-ink-muted">
              Las facturas que quedaron bloqueadas no se emiten solas: el local debe reintentarlas desde Facturación.
            </p>
          )}
        </>
      )}
    </div>
  );
}
