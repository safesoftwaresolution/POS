import React, { useEffect, useState } from 'react';
import { Boxes, Pencil, Plus, Power } from 'lucide-react';
import { Badge, Button, inputClass } from '../ui';
import useModal from '../../hooks/useModal';
import {
  changeProductPresentationStatusApi,
  createProductPresentationApi,
  getProductPresentationsApi,
  updateProductPresentationApi,
} from '../../services/productsApi';

const ICON_BTN = 'p-1.5 text-ink-muted rounded-lg hover:bg-gray-100 dark:hover:bg-white/10 cursor-pointer';
const EMPTY = { id: null, name: '', unitsPerPresentation: '', salePrice: '', barcode: '' };

/**
 * Presentations of a product (e.g. "Paquete x20"): another way to sell the SAME stock, which is always counted in
 * loose units. The pack brings its own price and barcode. The server enforces the rules (units >= 2, price not under
 * the cost of its units, unique barcode, at most 5 active); this form only shows what it answers.
 */
export default function ProductPresentationsSection({ productId, unitPurchasePrice = 0 }) {
  const { notify } = useModal();
  const [state, setState] = useState({ loading: true, list: [], error: '' });
  const [form, setForm] = useState(null);
  const [saving, setSaving] = useState(false);

  const load = () => getProductPresentationsApi(productId)
    .then((list) => setState({ loading: false, list, error: '' }))
    .catch((e) => setState({ loading: false, list: [], error: e.message || 'No se pudieron cargar las presentaciones.' }));

  useEffect(() => {
    let alive = true;
    getProductPresentationsApi(productId)
      .then((list) => { if (alive) setState({ loading: false, list, error: '' }); })
      .catch((e) => { if (alive) setState({ loading: false, list: [], error: e.message || 'No se pudieron cargar las presentaciones.' }); });
    return () => { alive = false; };
  }, [productId]);

  const run = async (action, failMessage) => {
    setSaving(true);
    try {
      await action();
      setForm(null);
      await load();
    } catch (e) {
      notify(`${failMessage}: ${e.message}`);
    } finally {
      setSaving(false);
    }
  };

  const units = Number(form?.unitsPerPresentation);
  const price = Number(form?.salePrice);
  const minPrice = unitPurchasePrice * (Number.isFinite(units) ? units : 0);
  const canSave = Boolean(form?.name.trim()) && units >= 2 && price > 0 && !saving;

  const save = () => run(() => {
    const command = {
      name: form.name.trim(),
      unitsPerPresentation: units,
      salePrice: price,
      barcode: form.barcode.trim() || null,
      unitMeasureCode: null,
    };
    return form.id
      ? updateProductPresentationApi(productId, form.id, command)
      : createProductPresentationApi(productId, command);
  }, 'No se pudo guardar la presentación');

  const toggle = (presentation) => run(
    () => changeProductPresentationStatusApi(productId, presentation.id, !presentation.active),
    'No se pudo cambiar el estado',
  );

  return (
    <div className="space-y-2.5 rounded-2xl border border-line p-3.5">
      <div className="flex items-center gap-2">
        <Boxes className="w-4 h-4 text-brand shrink-0" />
        <span className="text-[11px] font-bold uppercase tracking-wider text-ink-soft">Presentaciones (paquetes)</span>
      </div>

      {state.loading && <p className="text-[11px] text-ink-muted">Cargando presentaciones...</p>}
      {state.error && <p className="text-[11px] font-semibold text-red-500">{state.error}</p>}
      {!state.loading && !state.error && state.list.length === 0 && !form && (
        <p className="text-[11px] text-ink-muted">
          Sin presentaciones: solo se vende por unidad. Crea un paquete para venderlo con su propio precio y código; el
          stock sigue contándose en unidades sueltas.
        </p>
      )}

      {state.list.map((presentation) => (
        <div key={presentation.id} className="flex items-center justify-between gap-2 rounded-xl bg-page px-3 py-2">
          <div className="min-w-0 space-y-0.5">
            <p className="text-xs font-bold text-ink">
              {presentation.name}
              <span className="ml-2 font-semibold text-ink-muted">{presentation.unitsPerPresentation} uds</span>
            </p>
            <p className="text-[11px] font-mono text-ink-soft">
              ${presentation.salePrice.toLocaleString('es-CO')}
              {presentation.barcode ? ` · ${presentation.barcode}` : ''}
            </p>
            {!presentation.active && <Badge tone="neutral">Inactiva</Badge>}
          </div>
          <div className="flex items-center gap-1 shrink-0">
            <button
              type="button"
              title="Editar presentación"
              className={`${ICON_BTN} hover:text-brand`}
              onClick={() => setForm({
                id: presentation.id,
                name: presentation.name,
                unitsPerPresentation: String(presentation.unitsPerPresentation),
                salePrice: String(presentation.salePrice),
                barcode: presentation.barcode || '',
              })}
            >
              <Pencil className="w-4 h-4" />
            </button>
            <button
              type="button"
              title={presentation.active ? 'Desactivar' : 'Activar'}
              className={`${ICON_BTN} hover:text-red-600 dark:hover:text-red-400`}
              disabled={saving}
              onClick={() => toggle(presentation)}
            >
              <Power className="w-4 h-4" />
            </button>
          </div>
        </div>
      ))}

      {form ? (
        <div className="space-y-2 rounded-xl bg-page p-2.5">
          <div className="grid grid-cols-2 gap-2">
            <input
              className={inputClass}
              aria-label="Nombre"
              placeholder="Paquete x20"
              maxLength={60}
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
            />
            <input
              className={inputClass}
              aria-label="Unidades por presentación"
              placeholder="Unidades"
              inputMode="numeric"
              value={form.unitsPerPresentation}
              onChange={(e) => setForm({ ...form, unitsPerPresentation: e.target.value.replace(/\D/g, '').slice(0, 5) })}
            />
            <input
              className={inputClass}
              aria-label="Precio de venta"
              placeholder="Precio"
              inputMode="numeric"
              value={form.salePrice}
              onChange={(e) => setForm({ ...form, salePrice: e.target.value.replace(/\D/g, '').slice(0, 10) })}
            />
            <input
              className={`${inputClass} font-mono`}
              aria-label="Código de barras"
              placeholder="Código de barras (opcional)"
              maxLength={50}
              value={form.barcode}
              onChange={(e) => setForm({ ...form, barcode: e.target.value })}
            />
          </div>
          {units >= 2 && minPrice > 0 && price > 0 && price < minPrice && (
            <p className="text-[11px] font-semibold text-amber-600 dark:text-amber-400">
              El precio no puede ser menor que el costo de {units} unidades (${minPrice.toLocaleString('es-CO')}).
            </p>
          )}
          <div className="flex gap-2">
            <Button size="sm" disabled={!canSave} onClick={save}>Guardar</Button>
            <Button size="sm" variant="soft" disabled={saving} onClick={() => setForm(null)}>Cancelar</Button>
          </div>
        </div>
      ) : (
        <Button size="sm" variant="soft" icon={Plus} onClick={() => setForm({ ...EMPTY })}>Nueva presentación</Button>
      )}
    </div>
  );
}
