import React, { useEffect, useState } from 'react';
import { Modal, Button } from '../../ui';
import Pager from '../../ui/Pager';
import {
  getPurchaseInvoicesApi, getPurchaseInvoiceApi, downloadPurchaseInvoicePhotoApi,
} from '../../../services/purchaseImportsApi';
import useLoad from '../../../hooks/useLoad';
import { money, formatDateTime } from '../../../utils/format';

/** Las fotos se piden con la sesión y se muestran desde memoria: no existe un enlace público. */
function EvidencePhotos({ purchaseId }) {
  const [urls, setUrls] = useState([]);
  const [error, setError] = useState('');

  useEffect(() => {
    let cancelled = false;
    const created = [];
    (async () => {
      try {
        const audit = await getPurchaseInvoiceApi(purchaseId);
        for (const photo of audit.photos) {
          const blob = await downloadPurchaseInvoicePhotoApi(purchaseId, photo.position);
          if (cancelled) return;
          created.push(URL.createObjectURL(blob));
          setUrls([...created]);
        }
      } catch (err) {
        if (!cancelled) setError(err.message || 'No se pudo abrir la factura.');
      }
    })();
    return () => {
      cancelled = true;
      created.forEach((url) => URL.revokeObjectURL(url));
    };
  }, [purchaseId]);

  if (error) return <p role="alert" className="text-xs font-bold text-red-500">{error}</p>;
  if (urls.length === 0) return <p className="text-xs font-semibold text-ink-muted">Cargando fotos...</p>;
  return urls.map((url, index) => (
    <img key={url} src={url} alt={`Foto ${index + 1} de la factura`} className="w-full rounded-2xl border border-line" />
  ));
}

export default function InvoiceEvidenceModal({ onClose }) {
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState(null);
  const { data, loading, error } = useLoad(() => getPurchaseInvoicesApi(page), [page], { initial: null });
  const purchases = data?.content || [];

  return (
    <Modal title="Facturas ingresadas con foto" size="lg" onClose={onClose}>
      {selected ? (
        <>
          <Button variant="ghost" size="sm" onClick={() => setSelected(null)}>Volver a la lista</Button>
          <p className="text-xs font-bold text-ink">
            {selected.supplierName} · {selected.invoiceNumber || 'Sin número'} · {money(selected.totalAmount)}
          </p>
          <EvidencePhotos key={selected.purchaseId} purchaseId={selected.purchaseId} />
        </>
      ) : (
        <>
          {loading && <p className="text-xs font-semibold text-ink-muted">Cargando...</p>}
          {error && <p role="alert" className="text-xs font-bold text-red-500">No se pudo cargar la lista.</p>}
          {!loading && !error && purchases.length === 0 && (
            <p className="text-xs font-semibold text-ink-muted">Todavía no hay compras ingresadas con foto.</p>
          )}
          <ul className="divide-y divide-line">
            {purchases.map((purchase) => (
              <li key={purchase.purchaseId} className="flex items-center justify-between gap-3 py-2.5">
                <div className="min-w-0">
                  <p className="text-xs font-bold text-ink truncate">
                    {purchase.supplierName} · {purchase.invoiceNumber || 'Sin número'}
                  </p>
                  <p className="text-[11px] text-ink-muted">
                    {formatDateTime(purchase.confirmedAt)} · {purchase.confirmedBy} · {money(purchase.totalAmount)}
                  </p>
                </div>
                <Button variant="outline" size="sm" onClick={() => setSelected(purchase)}>Ver factura</Button>
              </li>
            ))}
          </ul>
          <Pager page={page} totalPages={data?.totalPages || 0} totalElements={data?.totalElements || 0} onChange={setPage} />
        </>
      )}
    </Modal>
  );
}
