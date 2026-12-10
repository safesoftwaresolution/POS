import React, { useState } from 'react';
import { Boxes, Pencil, Plus, Trash2 } from 'lucide-react';
import { Button } from '../ui';
import { EMPTY_PRESENTATION, MAX_PRESENTATIONS, canSavePresentation, presentationProblem } from '../../utils/presentations';
import PresentationForm from './PresentationForm';

const ICON_BTN = 'p-1.5 text-ink-muted rounded-lg hover:bg-gray-100 dark:hover:bg-white/10 cursor-pointer';

/**
 * Presentations of a product that does not exist yet: they stay in the form and travel with "Guardar Producto", which
 * creates the product and all of them together (if one is rejected, nothing is created). Once the product exists they
 * are managed one by one in ProductPresentationsSection.
 */
export default function DraftPresentationsSection({ drafts, onChange, unitPurchasePrice = 0 }) {
  // index of the draft being edited, or 'new'; null when the form is closed
  const [editing, setEditing] = useState(null);
  const [form, setForm] = useState(EMPTY_PRESENTATION);

  const open = (index) => {
    setEditing(index);
    setForm(index === 'new' ? EMPTY_PRESENTATION : drafts[index]);
  };

  const close = () => setEditing(null);

  const keep = () => {
    onChange(editing === 'new' ? [...drafts, form] : drafts.map((draft, i) => (i === editing ? form : draft)));
    close();
  };

  const remove = (index) => {
    onChange(drafts.filter((_, i) => i !== index));
    if (editing === index) close();
  };

  return (
    <div className="space-y-2.5 rounded-2xl border border-line p-3.5">
      <div className="flex items-center gap-2">
        <Boxes className="w-4 h-4 text-brand shrink-0" />
        <span className="text-[11px] font-bold uppercase tracking-wider text-ink-soft">Presentaciones (paquetes)</span>
      </div>

      {drafts.length === 0 && editing === null && (
        <p className="text-[11px] text-ink-muted">
          Opcional. Si también lo vendes por caja o paquete, agrégalo aquí con su precio (el código es opcional); en el
          punto de venta sale como un ítem más y el stock se sigue contando en unidades sueltas.
        </p>
      )}

      {drafts.map((draft, index) => (
        <div key={index} className="flex items-center justify-between gap-2 rounded-xl bg-page px-3 py-2">
          <div className="min-w-0 space-y-0.5">
            <p className="text-xs font-bold text-ink">
              {draft.name.trim()}
              <span className="ml-2 font-semibold text-ink-muted">{draft.unitsPerPresentation} uds</span>
            </p>
            <p className="text-[11px] font-mono text-ink-soft">
              ${Number(draft.salePrice).toLocaleString('es-CO')}
              {draft.barcode.trim() ? ` · ${draft.barcode.trim()}` : ''}
            </p>
            {/* The purchase price can change after the draft was added: say so before the server rejects the product. */}
            {!canSavePresentation(draft, unitPurchasePrice) && (
              <p className="text-[11px] font-semibold text-amber-600 dark:text-amber-400">
                {presentationProblem(draft, unitPurchasePrice)}
              </p>
            )}
          </div>
          <div className="flex items-center gap-1 shrink-0">
            <button type="button" title="Editar presentación" className={`${ICON_BTN} hover:text-brand`} onClick={() => open(index)}>
              <Pencil className="w-4 h-4" />
            </button>
            <button
              type="button"
              title="Quitar presentación"
              className={`${ICON_BTN} hover:text-red-600 dark:hover:text-red-400`}
              onClick={() => remove(index)}
            >
              <Trash2 className="w-4 h-4" />
            </button>
          </div>
        </div>
      ))}

      {editing !== null ? (
        <PresentationForm
          value={form}
          onChange={setForm}
          onSave={keep}
          onCancel={close}
          unitPurchasePrice={unitPurchasePrice}
          saveLabel={editing === 'new' ? 'Agregar' : 'Actualizar'}
        />
      ) : (
        drafts.length < MAX_PRESENTATIONS && (
          <Button size="sm" variant="soft" icon={Plus} onClick={() => open('new')}>Nueva presentación</Button>
        )
      )}
    </div>
  );
}
