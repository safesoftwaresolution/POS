import React, { useState } from 'react';
import { Edit3, Gift, Plus, Power, PowerOff, Search } from 'lucide-react';
import { changeComboStatusApi, createComboApi, getCombosApi, updateComboApi } from '../services/combosApi';
import { getPosCatalogApi } from '../services/productsApi';
import ComboFormModal from '../components/combos/ComboFormModal';
import { Badge, Button, Card, EmptyState, PageHeader } from '../components/ui';
import useModal from '../hooks/useModal';
import useLoad from '../hooks/useLoad';
import asList from '../utils/asList';
import { EMPTY_COMBO, comboCommand, comboForm } from '../utils/combos';
import { money } from '../utils/format';

const ICON_BTN = 'p-1.5 text-ink-muted rounded-lg hover:bg-gray-100 dark:hover:bg-white/10 cursor-pointer';

const describeComponents = (combo) => combo.components
  .map((c) => `${c.quantity}× ${c.presentationName ? `${c.productName} — ${c.presentationName}` : c.productName}`)
  .join(', ');

function StatusBadge({ combo }) {
  if (!combo.active) return <Badge>Inactivo</Badge>;
  // Active but a product or pack inside it was deactivated: the POS hides it until that is fixed.
  if (!combo.sellable) return <Badge tone="warning">No disponible</Badge>;
  return <Badge tone="success">Activo</Badge>;
}

/** Combos of the store: several products or packs sold together at a fixed price, as one line of the ticket. */
export default function CombosBento() {
  const { confirm, notify } = useModal();
  const [search, setSearch] = useState('');
  const [form, setForm] = useState(null);
  const [editing, setEditing] = useState(null);
  const [errorMsg, setErrorMsg] = useState('');
  const [saving, setSaving] = useState(false);

  const { data: combos, loading, reload } = useLoad(() => asList(getCombosApi()), [], { initial: [], autoRefresh: true });
  const { data: catalog } = useLoad(() => asList(getPosCatalogApi()), [], { initial: [] });

  const openCreate = () => { setEditing(null); setForm(EMPTY_COMBO); setErrorMsg(''); };
  const openEdit = (combo) => { setEditing(combo); setForm(comboForm(combo)); setErrorMsg(''); };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setSaving(true);
    try {
      if (form.id) {
        await updateComboApi(form.id, comboCommand(form));
      } else {
        await createComboApi(comboCommand(form));
      }
      setForm(null);
      reload();
    } catch (err) {
      setErrorMsg(err.message || 'No se pudo guardar el combo. Intenta nuevamente.');
    } finally {
      setSaving(false);
    }
  };

  const handleToggleStatus = async (combo) => {
    const activate = !combo.active;
    if (!activate) {
      const ok = await confirm(`"${combo.name}" dejará de aparecer en el punto de venta. Podrás reactivarlo cuando quieras.`, {
        title: 'Desactivar combo', confirmText: 'Desactivar', danger: false,
      });
      if (!ok) return;
    }
    try {
      await changeComboStatusApi(combo.id, activate);
      reload();
    } catch (err) {
      notify('No se pudo cambiar el estado del combo: ' + err.message);
    }
  };

  const q = search.trim().toLowerCase();
  const filtered = combos.filter((c) => !q || (c.name || '').toLowerCase().includes(q));

  return (
    <div className="space-y-6">
      <PageHeader
        title="Combos"
        subtitle="Productos y paquetes que se venden juntos a un precio fijo"
        actions={<Button icon={Plus} onClick={openCreate}>Nuevo Combo</Button>}
      />

      <Card className="space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="relative w-full sm:w-72">
            <Search className="w-4 h-4 text-ink-muted absolute left-3.5 top-2.5" />
            <input
              type="text"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Filtrar por nombre..."
              className="w-full pl-10 pr-3 py-1.5 bg-page border border-line rounded-2xl text-xs font-semibold text-ink placeholder-gray-400 dark:placeholder-gray-500 focus:outline-none focus:border-ink"
            />
          </div>
          <span className="text-xs font-bold text-ink-muted">{filtered.length} combos registrados</span>
        </div>

        {loading ? (
          <div className="py-12 text-center text-xs font-bold text-ink-muted">Consultando combos...</div>
        ) : filtered.length === 0 ? (
          <EmptyState
            icon={Gift}
            title="No se encontraron combos"
            description="Arma combos con tus productos y paquetes para venderlos juntos a un precio fijo en el punto de venta"
            action={<Button size="sm" onClick={openCreate}>+ Crear Primer Combo</Button>}
          />
        ) : (
          <div className="md:overflow-x-auto md:-mx-6">
            <table className="table-cards w-full text-left text-xs">
              <thead>
                <tr className="border-b border-line bg-gray-50/50 dark:bg-page text-ink-muted uppercase text-[10px] tracking-wider font-extrabold">
                  <th className="py-3 px-6">Combo</th>
                  <th className="py-3 px-3 text-right">Valor del combo</th>
                  <th className="py-3 px-3 text-right">Valor sugerido</th>
                  <th className="py-3 px-3">IVA</th>
                  <th className="py-3 px-3">Estado</th>
                  <th className="py-3 px-6 text-right">Acciones</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-100 dark:divide-line">
                {filtered.map((combo) => (
                  <tr
                    key={combo.id}
                    className="hover:bg-gray-50 dark:hover:bg-white/5 transition-colors group cursor-pointer"
                    onClick={() => openEdit(combo)}
                  >
                    <td data-label="" className="py-3 px-6 max-w-md">
                      <span className="font-bold text-sm text-ink block truncate group-hover:text-brand transition-colors">{combo.name}</span>
                      <span className="text-[11px] text-ink-soft block truncate">{describeComponents(combo)}</span>
                    </td>
                    <td data-label="Valor del combo" className="py-3 px-3 text-right font-black text-sm text-ink tabular-nums">{money(combo.salePrice)}</td>
                    <td data-label="Valor sugerido" className="py-3 px-3 text-right text-ink-soft tabular-nums">{money(combo.regularPrice)}</td>
                    <td data-label="IVA" className="py-3 px-3 text-ink-soft tabular-nums">{Number(combo.taxRate || 0)}%</td>
                    <td data-label="Estado" className="py-3 px-3"><StatusBadge combo={combo} /></td>
                    <td data-label="Acciones" className="py-3 px-6 text-right" onClick={(e) => e.stopPropagation()}>
                      <div className="flex items-center justify-end gap-1">
                        <button onClick={() => openEdit(combo)} title="Editar combo" className={`${ICON_BTN} hover:text-brand`}>
                          <Edit3 className="w-4 h-4" />
                        </button>
                        <button
                          onClick={() => handleToggleStatus(combo)}
                          title={combo.active ? 'Desactivar combo' : 'Reactivar combo'}
                          className={`${ICON_BTN} hover:text-amber-600 dark:hover:text-amber-400`}
                        >
                          {combo.active ? <PowerOff className="w-4 h-4" /> : <Power className="w-4 h-4" />}
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {form && (
        <ComboFormModal
          form={form}
          setForm={setForm}
          catalog={catalog}
          saved={editing?.components ?? []}
          errorMsg={errorMsg}
          saving={saving}
          onSubmit={handleSubmit}
          onClose={() => setForm(null)}
        />
      )}
    </div>
  );
}
