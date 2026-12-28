import React, { useEffect, useState } from 'react';
import { Boxes, Pencil, Plus, Power } from 'lucide-react';
import { Badge, Button } from '../ui';
import useModal from '../../hooks/useModal';
import {
  changeProductPresentationStatusApi,
  createProductPresentationApi,
  getProductPresentationsApi,
  updateProductPresentationApi,
} from '../../services/productsApi';
import { EMPTY_PRESENTATION, presentationCommand } from '../../utils/presentations';
import PresentationForm from './PresentationForm';

const ICON_BTN = 'p-1.5 text-ink-muted rounded-lg hover:bg-gray-100 dark:hover:bg-white/10 cursor-pointer';
const EMPTY = { id: null, ...EMPTY_PRESENTATION };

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

  const save = () => run(() => {
    const command = presentationCommand(form);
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
          Sin presentaciones: solo se vende por unidad. Crea un paquete para venderlo con su propio precio (el código es
          opcional); en el punto de venta sale como un ítem más y el stock sigue contándose en unidades sueltas.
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
        <PresentationForm
          value={form}
          onChange={setForm}
          onSave={save}
          onCancel={() => setForm(null)}
          saving={saving}
          unitPurchasePrice={unitPurchasePrice}
        />
      ) : (
        <Button size="sm" variant="soft" icon={Plus} onClick={() => setForm({ ...EMPTY })}>Nueva presentación</Button>
      )}
    </div>
  );
}
