import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import useModal from '../../hooks/useModal';
import { getPosSettingsApi, updatePosSettingsApi } from '../../services/settingsApi';

/** Interruptor del ADMINISTRATOR para mostrar u ocultar las imágenes de producto en el punto de venta. */
export default function PosImagesCard() {
  const { data, loading, setData } = useLoad(getPosSettingsApi, [], {
    initial: null, errorMessage: 'No se pudo cargar la preferencia de imágenes.',
  });
  const { notify } = useModal();
  const [saving, setSaving] = useState(false);

  const toggle = async (showProductImages) => {
    setSaving(true);
    try {
      setData(await updatePosSettingsApi({ showProductImages }));
    } catch (e) {
      notify(e?.message || 'No se pudo guardar la preferencia de imágenes.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <label className="bento-card p-6 flex items-start gap-3 cursor-pointer">
      <input
        type="checkbox"
        className="mt-0.5 w-4 h-4 accent-brand"
        checked={data?.showProductImages ?? false}
        disabled={!data || loading || saving}
        onChange={(e) => toggle(e.target.checked)}
      />
      <span>
        <span className="block text-sm font-extrabold text-ink">Mostrar imágenes en el punto de venta</span>
        <span className="block text-[11px] font-medium text-ink-soft">
          Apagado, las tarjetas son más compactas y no se descarga ninguna foto: útil en equipos o conexiones lentas.
        </span>
      </span>
    </label>
  );
}
