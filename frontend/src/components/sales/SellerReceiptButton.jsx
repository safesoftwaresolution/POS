import React, { useState } from 'react';
import { Printer } from 'lucide-react';
import useModal from '../../hooks/useModal';
import { getTodayTrackedProductsApi } from '../../services/reportsApi';
import { Button, Modal } from '../ui';
import { isoDaysAgo } from '../../utils/format';
import { printProductReceipt, printTrackedProducts } from '../../utils/printTrackedProducts';

const TITLE = { title: 'Imprimir tirilla' };

/**
 * Seller only: today's receipts of the products the administrator marked, all together or one by one. Only the names are
 * shown; the figures are read again on each print.
 */
export default function SellerReceiptButton({ store }) {
  const [products, setProducts] = useState(null);
  const [busy, setBusy] = useState(false);
  const { notify } = useModal();

  const load = async () => {
    setBusy(true);
    try {
      const rows = await getTodayTrackedProductsApi();
      if (rows?.length) return rows;
      notify('El administrador aún no ha marcado productos para la tirilla.', TITLE);
    } catch {
      notify('No se pudo cargar la tirilla. Inténtalo de nuevo.', TITLE);
    } finally {
      setBusy(false);
    }
    return null;
  };

  const open = async () => setProducts(await load());

  /** Without `productId`, the receipt with every product. */
  const print = async (productId) => {
    const rows = await load();
    if (!rows) return;
    const today = isoDaysAgo(0);
    const range = { from: today, to: today };
    const row = rows.find((r) => r.productId === productId);
    if (productId && !row) {
      setProducts(rows);
      notify('Ese producto ya no está marcado para la tirilla.', TITLE);
      return;
    }
    const printed = row ? printProductReceipt(row, range, store) : printTrackedProducts(rows, range, store);
    if (!printed) notify('No se pudo preparar la impresión. Inténtalo de nuevo.', TITLE);
  };

  return (
    <>
      <Button size="sm" variant="outline" icon={Printer} loading={busy && !products} onClick={open}>
        Imprimir tirilla
      </Button>
      {products && (
        <Modal title="Tirillas de hoy" size="sm" onClose={() => setProducts(null)}>
          <Button size="sm" icon={Printer} disabled={busy} onClick={() => print()}>Imprimir todos</Button>
          <ul className="divide-y divide-line">
            {products.map((p) => (
              <li key={p.productId} className="flex items-center justify-between gap-3 py-2">
                <span className="text-sm font-bold text-ink">{p.productName}</span>
                <Button size="sm" variant="outline" icon={Printer} disabled={busy}
                  aria-label={`Imprimir tirilla de ${p.productName}`} onClick={() => print(p.productId)}>
                  Imprimir
                </Button>
              </li>
            ))}
          </ul>
        </Modal>
      )}
    </>
  );
}
