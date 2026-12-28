import React, { useState } from 'react';
import { Pencil, Tag, Trash2 } from 'lucide-react';
import { Button, Card, EmptyState, Input } from '../ui';
import ProductPromotionsPanel from './ProductPromotionsPanel';
import useLoad from '../../hooks/useLoad';
import useModal from '../../hooks/useModal';
import {
  createPromotionApi, deletePromotionApi, getPromotionsApi, setPromotionsEnabledApi, updatePromotionApi,
} from '../../services/promotionsApi';
import { money } from '../../utils/format';
import { EMPTY_PROMOTION, MAX_NAME_LENGTH, promotionCommand, promotionForm, promotionProblem } from '../../utils/promotions';

const NONE = { enabled: false, promotions: [] };

/**
 * Promociones de monto fijo del local (solo ADMINISTRATOR): el interruptor que las muestra en el punto de venta,
 * el formulario para crear o editar una y la lista. Encendidas, el ticket del POS ofrece un botón por promoción.
 */
export default function PromotionsPanel() {
  const { confirm, notify } = useModal();
  const { data, loading, error, reload, setData } = useLoad(() => getPromotionsApi(), [], {
    initial: NONE,
    errorMessage: 'No se pudieron cargar las promociones.',
  });
  const [form, setForm] = useState(EMPTY_PROMOTION);
  const [saving, setSaving] = useState(false);
  const [switching, setSwitching] = useState(false);
  const [saveError, setSaveError] = useState('');

  const catalog = data ?? NONE;
  const promotions = catalog.promotions ?? [];
  const enabled = Boolean(catalog.enabled);
  const editing = form.id != null;
  const touched = form.name !== '' || form.amount !== '';
  const problem = promotionProblem(form, promotions);

  const change = (patch) => {
    setSaveError('');
    setForm((current) => ({ ...current, ...patch }));
  };

  const cancel = () => {
    setSaveError('');
    setForm(EMPTY_PROMOTION);
  };

  const toggle = async () => {
    const next = !enabled;
    setSwitching(true);
    setData({ ...catalog, enabled: next });
    try {
      await setPromotionsEnabledApi(next);
    } catch (err) {
      setData({ ...catalog, enabled });
      notify('No se pudo cambiar el interruptor: ' + err.message);
    } finally {
      setSwitching(false);
    }
  };

  const save = async (e) => {
    e.preventDefault();
    if (problem) return;
    setSaving(true);
    try {
      if (editing) {
        await updatePromotionApi(form.id, promotionCommand(form));
      } else {
        await createPromotionApi(promotionCommand(form));
      }
      setForm(EMPTY_PROMOTION);
      reload();
    } catch (err) {
      setSaveError(err.message);
    } finally {
      setSaving(false);
    }
  };

  const remove = async (promotion) => {
    const ok = await confirm(`"${promotion.name}" dejará de aparecer en el punto de venta. Las ventas ya hechas no cambian.`, {
      title: 'Eliminar promoción',
    });
    if (!ok) return;
    try {
      await deletePromotionApi(promotion.id);
      if (form.id === promotion.id) setForm(EMPTY_PROMOTION);
      reload();
    } catch (err) {
      notify('Error eliminando la promoción: ' + err.message);
    }
  };

  return (
    <div className="space-y-4">
      <Card className="flex items-center justify-between gap-4">
        <div className="min-w-0">
          <p className="text-sm font-extrabold text-ink">Promociones en el punto de venta</p>
          <p className="text-[11px] text-ink-soft">
            {enabled
              ? 'Encendidas: el ticket de venta muestra un botón por promoción encima del total a cobrar.'
              : 'Apagadas: el punto de venta no muestra ni acepta promociones.'}
          </p>
        </div>
        <button
          type="button"
          role="switch"
          aria-checked={enabled}
          aria-label="Promociones en el punto de venta"
          disabled={loading || switching || Boolean(error)}
          onClick={toggle}
          className={`relative w-12 h-7 shrink-0 rounded-full transition-colors cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed ${enabled ? 'bg-brand' : 'bg-gray-300 dark:bg-[#33333D]'}`}
        >
          <span className={`absolute top-1 left-1 w-5 h-5 rounded-full bg-white shadow-md transition-transform ${enabled ? 'translate-x-5' : 'translate-x-0'}`} />
        </button>
      </Card>

      <Card className="space-y-4">
        <form onSubmit={save} className="grid gap-3 sm:grid-cols-2 sm:items-end">
          <Input
            label={editing ? 'Editar promoción' : 'Nueva promoción'}
            placeholder="Ej: Cliente frecuente"
            maxLength={MAX_NAME_LENGTH}
            value={form.name}
            onChange={(e) => change({ name: e.target.value })}
          />
          <Input label="Valor a descontar" type="number" min="0.01" step="0.01" inputMode="decimal"
            placeholder="0" value={form.amount} onChange={(e) => change({ amount: e.target.value })} />
          <Input label="Compra mínima (solo bonos)" type="text" inputMode="decimal" placeholder="Vacío = promoción normal"
            value={form.minPurchase ?? ''} onChange={(e) => change({ minPurchase: e.target.value })} />
          <Input label="Bono válido desde" type="date" value={form.validFrom ?? ''}
            onChange={(e) => change({ validFrom: e.target.value })} />
          <Input label="Bono válido hasta" type="date" value={form.validUntil ?? ''}
            onChange={(e) => change({ validUntil: e.target.value })} />
          <Input label="Días sin bono" placeholder="2026-12-31" value={form.blockedDates ?? ''}
            onChange={(e) => change({ blockedDates: e.target.value })} />
          <div className="flex gap-2">
            <Button type="submit" loading={saving} disabled={Boolean(problem)}>{editing ? 'Guardar' : 'Crear'}</Button>
            {(editing || touched) && <Button variant="ghost" onClick={cancel}>Cancelar</Button>}
          </div>
        </form>
        {(saveError || (touched && problem)) && (
          <p className="text-[11px] font-semibold text-red-500">{saveError || problem}</p>
        )}

        {error ? (
          <p className="text-xs font-semibold text-red-500">{error}</p>
        ) : !loading && promotions.length === 0 ? (
          <EmptyState icon={Tag} title="Aún no hay promociones" description="Crea una con su nombre y el valor que se descuenta del total." />
        ) : (
          <ul className="divide-y divide-line">
            {promotions.map((promotion) => (
              <li key={promotion.id} className="flex items-center justify-between gap-3 py-3">
                <div className="min-w-0">
                  <p className="text-xs font-extrabold text-ink truncate">{promotion.name}</p>
                  <p className="text-[11px] font-semibold text-ink-soft tabular-nums">−{money(promotion.amount)} del total{promotion.minPurchase != null && ` · bono desde ${money(promotion.minPurchase)}`}</p>
                </div>
                <div className="flex gap-1 shrink-0">
                  <Button variant="ghost" size="sm" icon={Pencil} aria-label={`Editar ${promotion.name}`}
                    onClick={() => { setSaveError(''); setForm(promotionForm(promotion)); }}>
                    Editar
                  </Button>
                  <Button variant="ghost" size="sm" icon={Trash2} aria-label={`Eliminar ${promotion.name}`} onClick={() => remove(promotion)}>
                    Eliminar
                  </Button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </Card>

      <ProductPromotionsPanel />
    </div>
  );
}
