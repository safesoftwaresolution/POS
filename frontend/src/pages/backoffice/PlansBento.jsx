import React, { useState } from 'react';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { getPlansApi, updatePlanApi } from '../../services/backoffice/storesApi';
import { Badge, Button, Card, EmptyState, Input, Modal, MoneyInput, PageHeader } from '../../components/ui';
import useLoad from '../../hooks/useLoad';
import { formatPlanPrice } from '../../utils/planPrice';
import { planDocumentsLabel, planExtraPacks, planPackLabel } from '../../utils/planCatalog';
import { toDigits } from '../../utils/format';

const MAX_PACKS = 5;
const MAX_USERS = 1000;
const MAX_DOCUMENTS = 1000000;

// Stable React keys for the pack rows (they have no id until the backend stores them).
let packKeySeed = 0;
const newPackKey = () => { packKeySeed += 1; return packKeySeed; };

// An empty input means "not defined yet" and travels as null.
const toNullable = (digits) => (digits === '' ? null : Number(digits));
const onlyDigits = (value) => value.replace(/\D/g, '');

/** Returns the first problem of the form (same rules as the backend), or '' when it can be sent. */
function validate({ name, users, documents, billing, packs }) {
  if (!name.trim()) return 'El nombre del plan es obligatorio.';
  if (name.trim().length > 50) return 'El nombre del plan no puede pasar de 50 caracteres.';
  if (users === '' || Number(users) > MAX_USERS) return 'Los usuarios adicionales deben estar entre 0 y 1.000.';
  // Without a number the backend would apply no limit at all.
  if (billing && documents === '') return 'Indica cuántos documentos por año incluye un plan con facturación electrónica.';
  if (documents !== '' && Number(documents) > MAX_DOCUMENTS) return 'Los documentos por año no pueden pasar de 1.000.000.';
  if (packs.some((p) => p.documents === '' || p.price === '' || Number(p.documents) < 1)) {
    return 'Cada paquete necesita documentos y precio.';
  }
  if (packs.some((p) => Number(p.documents) > MAX_DOCUMENTS)) return 'Los documentos de un paquete no pueden pasar de 1.000.000.';
  if (new Set(packs.map((p) => Number(p.documents))).size !== packs.length) {
    return 'Los paquetes no pueden repetir la cantidad de documentos.';
  }
  return '';
}

function EditPlanModal({ plan, onClose, onSaved }) {
  const [name, setName] = useState(plan.name ?? '');
  const [users, setUsers] = useState(toDigits(plan.maxAdditionalUsers));
  const [monthly, setMonthly] = useState(toDigits(plan.monthlyPrice));
  const [yearly, setYearly] = useState(toDigits(plan.yearlyPrice));
  const [documents, setDocuments] = useState(toDigits(plan.includedDocumentsPerYear));
  const [billing, setBilling] = useState(plan.billingIncluded === true);
  const [packs, setPacks] = useState(() => planExtraPacks(plan).map((p) => ({
    key: newPackKey(), documents: toDigits(p.documents), price: toDigits(p.price),
  })));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const updatePack = (key, field, value) => setPacks((list) => list.map((p) => (p.key === key ? { ...p, [field]: value } : p)));
  const addPack = () => setPacks((list) => (list.length >= MAX_PACKS ? list : [...list, { key: newPackKey(), documents: '', price: '' }]));
  const removePack = (key) => setPacks((list) => list.filter((p) => p.key !== key));

  const handleSubmit = async (e) => {
    e.preventDefault();
    const problem = validate({ name, users, documents, billing, packs });
    if (problem) {
      setError(problem);
      return;
    }
    setError('');
    setSaving(true);
    try {
      await updatePlanApi(plan.code, {
        name: name.trim(),
        maxAdditionalUsers: Number(users),
        monthlyPrice: toNullable(monthly),
        yearlyPrice: toNullable(yearly),
        includedDocumentsPerYear: toNullable(documents),
        billingIncluded: billing,
        extraPacks: packs.map((p) => ({ documents: Number(p.documents), price: Number(p.price) })),
      });
      onSaved();
      onClose();
    } catch (err) {
      setError(err.message || 'No se pudo guardar el plan.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal title="Editar plan" subtitle={`Código ${plan.code}`} onClose={onClose} size="lg" dismissible={false}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <Input label="Nombre" value={name} maxLength={50} onChange={(e) => setName(e.target.value)} />
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <Input
            label="Usuarios adicionales"
            inputMode="numeric"
            autoComplete="off"
            value={users}
            onChange={(e) => setUsers(onlyDigits(e.target.value))}
          />
          <Input
            label="Documentos incluidos por año"
            inputMode="numeric"
            autoComplete="off"
            placeholder={billing ? 'Obligatorio' : 'Sin definir'}
            value={documents}
            onChange={(e) => setDocuments(onlyDigits(e.target.value))}
          />
          <MoneyInput label="Precio mensual (COP)" value={monthly} onChange={setMonthly} placeholder="Sin definir" />
          <MoneyInput label="Precio anual (COP)" value={yearly} onChange={setYearly} placeholder="Sin definir" />
        </div>
        <p className="text-[11px] font-medium text-ink-muted">
          Los usuarios adicionales se suman al administrador (de 0 a 1.000). Deja vacíos los precios que aún no estén definidos. Los documentos por año son obligatorios si el plan incluye facturación electrónica.
        </p>

        <label className="flex items-center gap-2 text-xs font-bold text-ink cursor-pointer">
          <input type="checkbox" checked={billing} onChange={(e) => setBilling(e.target.checked)} />
          Incluye facturación electrónica
        </label>

        <div className="space-y-2">
          <div className="flex items-center justify-between gap-3">
            <span className="text-[11px] font-bold uppercase tracking-wider text-ink-soft">Paquetes adicionales</span>
            <Button size="sm" variant="soft" icon={Plus} onClick={addPack} disabled={packs.length >= MAX_PACKS}>Agregar paquete</Button>
          </div>
          {packs.length === 0 && <p className="text-xs font-medium text-ink-muted">Sin paquetes adicionales.</p>}
          {packs.map((pack, index) => (
            <div key={pack.key} className="flex items-center gap-2">
              <input
                aria-label={`Documentos del paquete ${index + 1}`}
                placeholder="Documentos"
                inputMode="numeric"
                autoComplete="off"
                value={pack.documents}
                onChange={(e) => updatePack(pack.key, 'documents', onlyDigits(e.target.value))}
                className="w-full px-3.5 py-2.5 bg-page border border-line rounded-2xl text-xs font-semibold text-ink focus:outline-none focus:border-ink"
              />
              <MoneyInput
                aria-label={`Precio del paquete ${index + 1}`}
                placeholder="Precio"
                value={pack.price}
                onChange={(digits) => updatePack(pack.key, 'price', digits)}
              />
              <Button
                size="sm"
                variant="ghost"
                icon={Trash2}
                aria-label={`Quitar paquete ${index + 1}`}
                onClick={() => removePack(pack.key)}
              />
            </div>
          ))}
        </div>

        {error && <p className="text-xs font-semibold text-red-500">{error}</p>}
        <div className="flex justify-end gap-2 pt-2">
          <Button variant="soft" onClick={onClose}>Cancelar</Button>
          <Button type="submit" loading={saving}>Guardar</Button>
        </div>
      </form>
    </Modal>
  );
}

/** `embedded`: shown as a tab of the plans section, which already has the title. */
export default function PlansBento({ embedded = false }) {
  const { data: plans, loading, error, reload } = useLoad(getPlansApi, [], { initial: [] });
  const [editing, setEditing] = useState(null);

  return (
    <div className="space-y-6">
      {!embedded && <PageHeader title="Planes" subtitle="Catálogo de planes que ven los locales: nombre, precios, documentos y paquetes" />}

      <Card>
        {loading ? (
          <div className="py-12 text-center text-xs font-bold text-ink-muted">Consultando planes...</div>
        ) : error ? (
          <p className="py-12 text-center text-xs font-semibold text-red-500">{error}</p>
        ) : plans.length === 0 ? (
          <EmptyState title="No hay planes" description="El catálogo de planes está vacío" />
        ) : (
          <div className="md:overflow-x-auto">
            <table className="table-cards w-full text-left text-xs">
              <thead>
                <tr className="text-ink-muted font-bold border-b border-line">
                  <th className="py-2 pr-4">Plan</th>
                  <th className="py-2 pr-4">Código</th>
                  <th className="py-2 pr-4">Usuarios activos</th>
                  <th className="py-2 pr-4">Mensual</th>
                  <th className="py-2 pr-4">Anual</th>
                  <th className="py-2 pr-4">Documentos</th>
                  <th className="py-2 pr-4">Facturación</th>
                  <th className="py-2 pr-4">Paquetes</th>
                  <th className="py-2" />
                </tr>
              </thead>
              <tbody>
                {plans.map((p) => {
                  const packs = planExtraPacks(p);
                  return (
                    <tr key={p.code} className="border-b border-line last:border-0 text-ink">
                      <td data-label="" className="py-3 pr-4 font-extrabold">{p.name}</td>
                      <td data-label="Código" className="py-3 pr-4 font-mono text-ink-soft">{p.code}</td>
                      <td data-label="Usuarios activos" className="py-3 pr-4">{p.maxActiveUsers}</td>
                      <td data-label="Mensual" className="py-3 pr-4">{formatPlanPrice(p.monthlyPrice)}</td>
                      <td data-label="Anual" className="py-3 pr-4">{formatPlanPrice(p.yearlyPrice)}</td>
                      <td data-label="Documentos" className="py-3 pr-4">{planDocumentsLabel(p)}</td>
                      <td data-label="Facturación" className="py-3 pr-4">
                        <Badge tone={p.billingIncluded === true ? 'brand' : undefined}>
                          {p.billingIncluded === true ? 'Incluida' : 'No incluye'}
                        </Badge>
                      </td>
                      <td data-label="Paquetes" className="py-3 pr-4">
                        {packs.length === 0 ? (
                          <span className="text-ink-muted">Sin paquetes</span>
                        ) : (
                          <div className="flex flex-wrap gap-1">
                            {packs.map((pack) => <Badge key={pack.documents}>{planPackLabel(pack)}</Badge>)}
                          </div>
                        )}
                      </td>
                      <td data-label="Acciones" className="py-3 text-right">
                        <Button size="sm" variant="soft" icon={Pencil} onClick={() => setEditing(p)}>Editar</Button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {editing && <EditPlanModal plan={editing} onClose={() => setEditing(null)} onSaved={reload} />}
    </div>
  );
}
