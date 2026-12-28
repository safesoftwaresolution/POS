import React, { useState } from 'react';
import { Pencil, Tag, Trash2 } from 'lucide-react';
import { Button, Card, EmptyState, Input, MoneyInput, Select } from '../ui';
import useDebouncedValue from '../../hooks/useDebouncedValue';
import useLoad from '../../hooks/useLoad';
import useModal from '../../hooks/useModal';
import {
  createProductPromotionApi, deleteProductPromotionApi, getProductPromotionsApi, updateProductPromotionApi,
} from '../../services/promotionsApi';
import { getProductPresentationsApi, getProductsApi } from '../../services/productsApi';
import asList from '../../utils/asList';
import { formatLongDate, money } from '../../utils/format';
import {
  MAX_DURATION_DAYS, MAX_REQUIRED_QUANTITY, MAX_NAME_LENGTH, emptyProductPromotion, productPromotionCommand, productPromotionForm,
  durationUntil, lastDayOf, productPromotionProblem, promotionStatus,
} from '../../utils/productPromotions';

const STATUS = {
  active: { label: 'Vigente', className: 'text-emerald-600 dark:text-emerald-400' },
  upcoming: { label: 'Próxima', className: 'text-amber-600 dark:text-amber-400' },
  ended: { label: 'Terminada', className: 'text-ink-muted' },
};

/**
 * Promociones de precio fijo de un producto o de una de sus presentaciones (solo ADMINISTRATOR): nombre, producto,
 * presentación (o la unidad suelta), precio, desde qué día y cuántos días dura. En el punto de venta, un producto con
 * promoción vigente deja elegir entre el precio normal y la promoción, y la venta guarda cuál se usó.
 */
export default function ProductPromotionsPanel({ switchedOff = false }) {
  const { confirm, notify } = useModal();
  const { data: promotions, loading, error, reload } = useLoad(() => asList(getProductPromotionsApi()), [], {
    initial: [],
    errorMessage: 'No se pudieron cargar las promociones de producto.',
  });
  const [form, setForm] = useState(emptyProductPromotion);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState('');
  // A last day that gives no valid duration stays on screen as typed, until another date or duration replaces it.
  const [endDraft, setEndDraft] = useState(null);
  const [search, setSearch] = useState('');
  const query = useDebouncedValue(search.trim(), 300);

  // Products matching the search (plus the one being edited, so its name is always an option).
  const { data: found } = useLoad(() => (query.length >= 2 ? asList(getProductsApi(query)) : Promise.resolve([])), [query], { initial: [] });
  const { data: presentations } = useLoad(
    () => (form.productId ? asList(getProductPresentationsApi(form.productId)) : Promise.resolve([])),
    [form.productId],
    { initial: [] },
  );

  const editing = form.id != null;
  const problem = productPromotionProblem(form, promotions);
  const touched = form.name !== '' || form.productId !== '' || form.promoPrice !== '';
  const productOptions = found.some((p) => String(p.id) === form.productId) || !form.productId
    ? found
    : [{ id: Number(form.productId), name: promotions.find((p) => String(p.productId) === form.productId)?.productName ?? `Producto ${form.productId}` }, ...found];

  // Normal price of what the promotion applies to, to warn when the "promotion" is not cheaper.
  const target = form.presentationId
    ? presentations.find((p) => String(p.id) === form.presentationId)
    : productOptions.find((p) => String(p.id) === form.productId);
  const normalTotal = Number(target?.salePrice || 0) * Number(form.requiredQuantity || 1);
  const notCheaper = normalTotal > 0 && Number(form.promoPrice) >= normalTotal;
  const lastDay = lastDayOf(form.startsOn, form.durationDays);

  const change = (patch) => {
    setSaveError('');
    setEndDraft(null);
    setForm((current) => ({ ...current, ...patch }));
  };

  const changeLastDay = (endsOn) => {
    const days = durationUntil(form.startsOn, endsOn);
    change({ durationDays: days ? String(days) : '' });
    if (!days) setEndDraft(endsOn);
  };

  const cancel = () => {
    setEndDraft(null);
    setSaveError('');
    setSearch('');
    setForm(emptyProductPromotion());
  };

  const save = async (e) => {
    e.preventDefault();
    if (problem) return;
    setSaving(true);
    try {
      if (editing) {
        await updateProductPromotionApi(form.id, productPromotionCommand(form));
      } else {
        await createProductPromotionApi(productPromotionCommand(form));
      }
      cancel();
      reload();
    } catch (err) {
      setSaveError(err.message);
    } finally {
      setSaving(false);
    }
  };

  const remove = async (promotion) => {
    const ok = await confirm(`"${promotion.name}" dejará de ofrecerse en el punto de venta. Las ventas ya hechas conservan la promoción en su línea.`, {
      title: 'Eliminar promoción de producto',
    });
    if (!ok) return;
    try {
      await deleteProductPromotionApi(promotion.id);
      if (form.id === promotion.id) cancel();
      reload();
    } catch (err) {
      notify('Error eliminando la promoción: ' + err.message);
    }
  };

  return (
    <Card className="space-y-4">
      <div>
        <p className="text-sm font-extrabold text-ink">Promociones de producto (precio fijo)</p>
        <p className="text-[11px] text-ink-soft">
          Liga un precio promocional a un producto o a una de sus presentaciones por unos días. En el punto de venta se
          elige entre el precio normal y la promoción, y el recibo deja constancia de la que se usó.
        </p>
      </div>

      {switchedOff && (
        <p role="status" className="text-[11px] font-semibold text-amber-600 dark:text-amber-400">
          Las promociones están apagadas: el punto de venta no las muestra. Enciende el interruptor de arriba.
        </p>
      )}

      <form onSubmit={save} className="grid gap-3 sm:grid-cols-2">
        <Input
          label={editing ? 'Editar promoción' : 'Nombre de la promoción'}
          placeholder="Ej: Preventa diciembre"
          maxLength={MAX_NAME_LENGTH}
          value={form.name}
          onChange={(e) => change({ name: e.target.value })}
        />
        <Input label="Buscar producto" placeholder="Escribe 2 letras o más" value={search}
          onChange={(e) => setSearch(e.target.value)} />
        <Select label="Producto" value={form.productId} onChange={(e) => change({ productId: e.target.value, presentationId: '' })}>
          <option value="">Elige un producto…</option>
          {productOptions.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
        </Select>
        <Select label="Se aplica a" value={form.presentationId} disabled={!form.productId}
          onChange={(e) => change({ presentationId: e.target.value })}>
          <option value="">
            Unidad suelta del producto{target && !form.presentationId && target.salePrice != null ? ` (${money(target.salePrice)})` : ''}
          </option>
          {presentations.filter((p) => p.active).map((p) => (
            <option key={p.id} value={p.id}>{p.name} ({money(p.salePrice)})</option>
          ))}
        </Select>
        <Input label="Unidades iguales requeridas" type="number" min="1" max={MAX_REQUIRED_QUANTITY} step="1"
          value={form.requiredQuantity} onChange={(e) => change({ requiredQuantity: e.target.value })} />
        <MoneyInput decimals label={Number(form.requiredQuantity) > 1 ? `Precio de las ${form.requiredQuantity} unidades` : 'Precio promocional (fijo)'} placeholder="0"
          value={form.promoPrice} onChange={(promoPrice) => change({ promoPrice })} />
        <div className="grid grid-cols-2 gap-3 sm:col-span-2 sm:grid-cols-3">
          <Input label="Desde" type="date" value={form.startsOn} onChange={(e) => change({ startsOn: e.target.value })} />
          <Input label="Días que dura" type="number" min="1" max={MAX_DURATION_DAYS} step="1" value={form.durationDays}
            onChange={(e) => change({ durationDays: e.target.value })} />
          <div className="col-span-2 sm:col-span-1">
            <Input label="Hasta" type="date" min={form.startsOn} value={endDraft ?? lastDay ?? ''}
              onChange={(e) => changeLastDay(e.target.value)} />
          </div>
        </div>
        <div className="flex gap-2 sm:col-span-2">
          <Button type="submit" loading={saving} disabled={Boolean(problem)}>{editing ? 'Guardar' : 'Crear'}</Button>
          {(editing || touched) && <Button variant="ghost" onClick={cancel}>Cancelar</Button>}
        </div>
      </form>
      {notCheaper && (
        <p role="status" className="text-[11px] font-semibold text-amber-600 dark:text-amber-400">
          El precio promocional no es menor que el normal ({money(normalTotal)}). Revisa la opción «Se aplica a».
        </p>
      )}
      {(saveError || (touched && problem)) && (
        <p className="text-[11px] font-semibold text-red-500">{saveError || problem}</p>
      )}

      {error ? (
        <p className="text-xs font-semibold text-red-500">{error}</p>
      ) : !loading && promotions.length === 0 ? (
        <EmptyState icon={Tag} title="Aún no hay promociones de producto"
          description="Crea una con el producto o la presentación, su precio fijo y los días que dura." />
      ) : (
        <ul className="divide-y divide-line">
          {promotions.map((promotion) => {
            const status = STATUS[promotionStatus(promotion)];
            return (
              <li key={promotion.id} className="flex items-center justify-between gap-3 py-3">
                <div className="min-w-0">
                  <p className="text-xs font-extrabold text-ink truncate">
                    {promotion.name} <span className={`ml-1 text-[10px] uppercase ${status.className}`}>{status.label}</span>
                  </p>
                  <p className="text-[11px] font-semibold text-ink-soft">
                    {promotion.productName}{promotion.presentationName ? ` — ${promotion.presentationName}` : ' (unidad suelta)'}
                    {' · '}<span className="tabular-nums">{promotion.requiredQuantity > 1 ? `${promotion.requiredQuantity} por ` : ''}{money(promotion.promoPrice)}</span>
                  </p>
                  <p className="text-[11px] text-ink-muted">
                    Del {formatLongDate(`${promotion.startsOn}T00:00:00`)} al {formatLongDate(`${promotion.endsOn}T00:00:00`)} · {promotion.durationDays} {promotion.durationDays === 1 ? 'día' : 'días'}
                  </p>
                </div>
                <div className="flex gap-1 shrink-0">
                  <Button variant="ghost" size="sm" icon={Pencil} aria-label={`Editar ${promotion.name}`}
                    onClick={() => { setSaveError(''); setEndDraft(null); setSearch(''); setForm(productPromotionForm(promotion)); }}>
                    Editar
                  </Button>
                  <Button variant="ghost" size="sm" icon={Trash2} aria-label={`Eliminar ${promotion.name}`} onClick={() => remove(promotion)}>
                    Eliminar
                  </Button>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </Card>
  );
}
