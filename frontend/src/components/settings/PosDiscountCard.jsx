import React, { useState } from 'react';
import useLoad from '../../hooks/useLoad';
import useModal from '../../hooks/useModal';
import { Button, Input } from '../ui';
import { getPosSettingsApi, updatePosSettingsApi } from '../../services/settingsApi';

/** Tope de descuento que puede dar un vendedor. Administrador y supervisor no tienen tope. */
export default function PosDiscountCard() {
  const { data, setData } = useLoad(getPosSettingsApi, [], {
    initial: null, errorMessage: 'No se pudo cargar el tope de descuento.',
  });
  const { notify } = useModal();
  const [typed, setTyped] = useState(null);
  const [saving, setSaving] = useState(false);
  const value = typed ?? String(data?.maxSellerDiscountPercent ?? '');

  const save = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      // Se lee de nuevo para no revertir la preferencia de imágenes que guarda la otra tarjeta.
      const current = await getPosSettingsApi();
      setData(await updatePosSettingsApi({ ...current, maxSellerDiscountPercent: Number(value) }));
      setTyped(null);
    } catch (err) {
      notify(err?.message || 'No se pudo guardar el tope de descuento.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={save} className="bento-card p-6 space-y-2">
      <label htmlFor="max-discount" className="block text-sm font-extrabold text-ink">Descuento máximo del vendedor (%)</label>
      <p className="text-[11px] font-medium text-ink-soft">En 0, solo administrador y supervisor pueden dar descuentos.</p>
      <div className="flex items-center gap-2">
        <Input id="max-discount" type="number" min="0" max="100" step="any" required value={value}
          disabled={!data} onChange={(e) => setTyped(e.target.value)} />
        <Button type="submit" loading={saving} disabled={!data || typed === null}>Guardar</Button>
      </div>
    </form>
  );
}
