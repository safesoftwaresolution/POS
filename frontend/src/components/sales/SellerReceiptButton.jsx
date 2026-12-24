import React, { useState } from 'react';
import { Printer } from 'lucide-react';
import useModal from '../../hooks/useModal';
import { getTodayTrackedProductsApi } from '../../services/reportsApi';
import { Button } from '../ui';
import { isoDaysAgo } from '../../utils/format';
import { printTrackedProducts } from '../../utils/printTrackedProducts';

const TITLE = { title: 'Imprimir tirilla' };

/** Seller only: prints today's receipt of the products the administrator marked. Nothing to choose. */
export default function SellerReceiptButton({ store }) {
  const [printing, setPrinting] = useState(false);
  const { notify } = useModal();

  const print = async () => {
    setPrinting(true);
    try {
      const rows = await getTodayTrackedProductsApi();
      if (!rows?.length) {
        notify('El administrador aún no ha marcado productos para la tirilla.', TITLE);
        return;
      }
      const today = isoDaysAgo(0);
      if (!printTrackedProducts(rows, { from: today, to: today }, store)) {
        notify('No se pudo preparar la impresión. Inténtalo de nuevo.', TITLE);
      }
    } catch {
      notify('No se pudo cargar la tirilla. Inténtalo de nuevo.', TITLE);
    } finally {
      setPrinting(false);
    }
  };

  return (
    <Button size="sm" variant="outline" icon={Printer} loading={printing} onClick={print}>
      Imprimir tirilla
    </Button>
  );
}
