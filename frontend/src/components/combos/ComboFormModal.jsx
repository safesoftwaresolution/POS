import React, { useMemo, useState } from 'react';
import { AlertCircle, Plus, Search, Trash2 } from 'lucide-react';
import { Button, Input, Modal, MoneyInput, Select } from '../ui';
import { catalogEntries } from '../../utils/posCatalog';
import {
  COMBO_TAX_RATES, MAX_COMPONENTS, addComponent, applySuggestedPrice, comboProblem, componentLabel, componentPrice,
  removeComponent, setComponentQuantity, suggestedPrice,
} from '../../utils/combos';
import { money } from '../../utils/format';

const MAX_RESULTS = 8;

/**
 * Create or edit a combo, in this order: name, the products or packs it brings, then its value. Once it has products,
 * the form shows the suggested value (their sum at today's prices) and the combo value, which the administrator types
 * or takes from the suggestion. `catalog` is the active POS catalog (products with their packs); `saved` are the
 * components the combo had, to name the ones no longer in it.
 */
export default function ComboFormModal({ form, setForm, catalog, saved = [], errorMsg, saving, onSubmit, onClose }) {
  const [query, setQuery] = useState('');
  const set = (patch) => setForm({ ...form, ...patch });
  const results = useMemo(
    () => (query.trim() ? catalogEntries(catalog, { query }).slice(0, MAX_RESULTS) : []),
    [catalog, query],
  );
  const suggested = suggestedPrice(form.components, catalog);
  const price = Number(form.salePrice) || 0;
  const problem = comboProblem(form);
  const full = form.components.length >= MAX_COMPONENTS;

  const add = (item, presentation) => {
    setForm(addComponent(form, item, presentation));
    setQuery('');
  };

  return (
    <Modal title={form.id ? 'Editar Combo' : 'Nuevo Combo'} onClose={onClose} dismissible={false} size="lg">
      <form onSubmit={onSubmit} className="space-y-4">
        {errorMsg && (
          <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-xl text-xs font-bold flex items-center gap-2">
            <AlertCircle className="w-4 h-4 shrink-0" />
            <span>{errorMsg}</span>
          </div>
        )}

        <Input label="Nombre" value={form.name} onChange={(e) => set({ name: e.target.value })} placeholder="Combo desayuno" maxLength={100} required />

        <div className="space-y-2">
          <span className="block text-[11px] font-bold uppercase tracking-wider text-ink-soft">
            Productos del combo ({form.components.length}/{MAX_COMPONENTS})
          </span>
          <div className="relative">
            <Search className="w-4 h-4 text-ink-muted absolute left-3.5 top-3" />
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              disabled={full}
              placeholder={full ? `Máximo ${MAX_COMPONENTS} productos` : 'Busca un producto o paquete por nombre o código...'}
              aria-label="Buscar producto para el combo"
              className="w-full pl-10 pr-3 py-2.5 bg-page border border-line rounded-2xl text-xs font-semibold text-ink placeholder-gray-400 dark:placeholder-gray-500 focus:outline-none focus:border-ink disabled:opacity-60"
            />
          </div>
          {query.trim() && (
            <div className="border border-line rounded-2xl divide-y divide-gray-100 dark:divide-line overflow-hidden">
              {results.length === 0 ? (
                <p className="px-3 py-2.5 text-xs font-semibold text-ink-muted">Sin coincidencias en el catálogo activo.</p>
              ) : results.map(({ key, item, presentation }) => (
                <button
                  key={key}
                  type="button"
                  onClick={() => add(item, presentation)}
                  className="w-full flex items-center justify-between gap-3 px-3 py-2 text-left hover:bg-gray-50 dark:hover:bg-white/5 cursor-pointer"
                >
                  <span className="text-xs font-bold text-ink truncate">
                    {presentation ? `${item.name} — ${presentation.name}` : item.name}
                    {presentation && <span className="ml-1.5 text-[10px] font-bold text-brand">{presentation.unitsPerPresentation} uds</span>}
                  </span>
                  <span className="flex items-center gap-2 shrink-0 text-xs font-semibold text-ink-soft tabular-nums">
                    {money(presentation ? presentation.salePrice : item.salePrice)}
                    <Plus className="w-4 h-4 text-brand" />
                  </span>
                </button>
              ))}
            </div>
          )}

          {form.components.length === 0 ? (
            <p className="px-3 py-4 text-center text-xs font-semibold text-ink-muted border border-dashed border-line rounded-2xl">
              Busca y agrega los productos o paquetes que trae el combo.
            </p>
          ) : (
            <ul className="border border-line rounded-2xl divide-y divide-gray-100 dark:divide-line">
              {form.components.map((component, index) => {
                const unitPrice = componentPrice(component, catalog);
                return (
                  <li key={`${component.productId}-${component.presentationId ?? 'u'}`} className="flex items-center gap-3 px-3 py-2">
                    <div className="flex-1 min-w-0">
                      <span className="block text-xs font-bold text-ink truncate">{componentLabel(component, catalog, saved)}</span>
                      <span className="block text-[11px] text-ink-muted tabular-nums">
                        {unitPrice == null ? 'Inactivo: actívalo o quítalo del combo' : `${money(unitPrice)} c/u`}
                      </span>
                    </div>
                    <input
                      type="number"
                      min="1"
                      max="1000"
                      step="1"
                      value={component.quantity}
                      onChange={(e) => setForm(setComponentQuantity(form, index, e.target.value))}
                      aria-label={`Cantidad de ${componentLabel(component, catalog, saved)}`}
                      className="w-20 px-2.5 py-1.5 bg-page border border-line rounded-xl text-xs font-bold text-ink text-center focus:outline-none focus:border-ink"
                    />
                    <button
                      type="button"
                      onClick={() => setForm(removeComponent(form, index))}
                      title="Quitar del combo"
                      className="p-1.5 text-ink-muted rounded-lg hover:bg-gray-100 dark:hover:bg-white/10 hover:text-red-600 dark:hover:text-red-400 cursor-pointer"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
        </div>

        {form.components.length > 0 && (
          <div className="space-y-3 p-3 rounded-2xl bg-page">
            <div className="flex items-center justify-between gap-3">
              <div>
                <span className="block text-[11px] font-bold uppercase tracking-wider text-ink-soft">Valor sugerido</span>
                <span className="block text-[11px] text-ink-muted">Suma de sus productos a su precio de hoy</span>
              </div>
              <span className="text-base font-black text-ink tabular-nums">{money(suggested)}</span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <div className="sm:col-span-2">
                <MoneyInput label="Valor del combo (IVA incluido)" value={form.salePrice} onChange={(salePrice) => set({ salePrice })} placeholder="Escribe el valor o usa el sugerido" required />
              </div>
              <Select label="IVA" value={form.taxRate} onChange={(e) => set({ taxRate: e.target.value })}>
                <option value="">Automático</option>
                {COMBO_TAX_RATES.map((rate) => <option key={rate} value={rate}>{rate}%</option>)}
              </Select>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2">
              <Button variant="outline" size="sm" onClick={() => setForm(applySuggestedPrice(form, catalog))} disabled={suggested <= 0}>
                Usar valor sugerido
              </Button>
              {price > 0 && suggested > price && (
                <span className="text-xs text-emerald-600 dark:text-emerald-400 font-bold tabular-nums">El cliente ahorra {money(suggested - price)}</span>
              )}
              {price > suggested && suggested > 0 && (
                <span className="text-xs text-amber-700 dark:text-amber-400 font-bold">El combo vale más que el valor sugerido</span>
              )}
            </div>
            {form.taxRate === '' && (
              <p className="text-[11px] text-ink-muted">IVA automático: el combo cobra el IVA más alto de sus productos.</p>
            )}
          </div>
        )}

        {problem && form.name.trim() && <p className="text-[11px] font-semibold text-ink-muted">{problem}</p>}

        <div className="flex gap-2 pt-2">
          <Button variant="soft" className="w-1/2" onClick={onClose}>Cancelar</Button>
          <Button type="submit" className="w-1/2" loading={saving} disabled={Boolean(problem)}>
            {form.id ? 'Guardar Cambios' : 'Crear Combo'}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
