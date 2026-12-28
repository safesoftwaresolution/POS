import React, { useState } from 'react';
import useStoreTemplate from '../../hooks/useStoreTemplate';
import useModal from '../../hooks/useModal';
import { updatePosPreferenceApi } from '../../services/storesApi';

/** Interruptor del ADMINISTRATOR para mostrar u ocultar el punto de venta en el local activo. */
export default function PosPreferenceCard() {
  const { showPos, loading, reload } = useStoreTemplate();
  const { notify } = useModal();
  const [saving, setSaving] = useState(false);

  const toggle = async (usesPos) => {
    setSaving(true);
    try {
      await updatePosPreferenceApi(usesPos);
      await reload();
    } catch (e) {
      notify(e?.message || 'No se pudo guardar la preferencia del punto de venta.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <label className="bento-card p-6 flex items-start gap-3 cursor-pointer">
      <input
        type="checkbox"
        className="mt-0.5 w-4 h-4 accent-brand"
        checked={showPos}
        disabled={loading || saving}
        onChange={(e) => toggle(e.target.checked)}
      />
      <span>
        <span className="block text-sm font-extrabold text-ink">Usar el punto de venta</span>
        <span className="block text-[11px] font-medium text-ink-soft">
          Si lo apagas se oculta de tu menú. Los vendedores lo siguen teniendo.
        </span>
      </span>
    </label>
  );
}
