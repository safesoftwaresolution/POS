import React, { useState } from 'react';
import {
  Receipt,
  Key,
  Wifi,
  CheckCircle2,
  XCircle,
  PauseCircle,
  Clock,
  AlertCircle,
  X,
  RefreshCw,
  ArrowLeftRight,
  ChevronDown,
  ListChecks
} from 'lucide-react';
import {
  listBackofficeBillingByStatusApi,
  getBackofficeStoreBillingApi,
  getStoreBillingSetupApi,
  updateBackofficeBillingCompanyIdApi,
  testBackofficeBillingConnectionApi,
  switchBackofficeBillingEnvironmentApi,
  transitionBackofficeBillingStatusApi
} from '../../services/backoffice/billingApi';
import { getBackofficeStoresApi } from '../../services/backoffice/storesApi';
import useModal from '../../hooks/useModal';
import useLoad from '../../hooks/useLoad';
import asList from '../../utils/asList';
import { Stepper } from '../../components/ui';
import FiscalSummary from '../../components/invoicing/FiscalSummary';
import DocumentQuotaPanel from '../../components/backoffice/DocumentQuotaPanel';
import { ENVIRONMENT_LABELS, toStepperSteps } from '../../components/invoicing/setupSteps';

const STATUSES = ['IN_SETUP', 'ACTIVE', 'SUSPENDED', 'NOT_REQUESTED'];

const STATUS_LABELS = {
  NOT_REQUESTED: 'Sin solicitar',
  IN_SETUP: 'En configuración',
  ACTIVE: 'Activo',
  SUSPENDED: 'Suspendido'
};

const STATUS_STYLES = {
  NOT_REQUESTED: 'bg-gray-100 dark:bg-white/10 text-gray-600 dark:text-gray-300',
  IN_SETUP: 'bg-amber-100 dark:bg-amber-500/20 text-amber-700 dark:text-amber-400 border border-amber-500/20',
  ACTIVE: 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border border-emerald-500/20',
  SUSPENDED: 'bg-red-100 dark:bg-red-500/20 text-red-600 dark:text-red-400 border border-red-500/20'
};

// Espejo de BillingActivationStatus#canTransitionTo (backend/src/main/java/.../billing/dto/BillingActivationStatus.java).
// El backend es quien valida de verdad; esto solo evita ofrecer botones que sabemos que van a fallar.
const TRANSITIONS = {
  NOT_REQUESTED: ['IN_SETUP'],
  IN_SETUP: ['ACTIVE', 'SUSPENDED'],
  ACTIVE: ['SUSPENDED'],
  SUSPENDED: ['ACTIVE']
};

const REASON_REQUIRED = new Set(['SUSPENDED']);

export default function BillingBento() {
  const { notify, confirm } = useModal();
  const [statusFilter, setStatusFilter] = useState('IN_SETUP');
  const { data: rows, loading, error: errorMsg, reload: reloadRows } = useLoad(
    () => asList(listBackofficeBillingByStatusApi(statusFilter)),
    [statusFilter],
    { initial: [], autoRefresh: true, errorMessage: 'Error al cargar el estado de facturación.' },
  );
  const { data: storesById } = useLoad(
    async () => {
      const data = await getBackofficeStoresApi('ALL', '', 0, 500);
      return Object.fromEntries((data.content || []).map((s) => [s.id, s]));
    },
    [],
    { initial: {}, autoRefresh: true },
  );

  const [detail, setDetail] = useState(null);
  const [setup, setSetup] = useState(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [envTab, setEnvTab] = useState('SANDBOX');
  const [companyIdForm, setCompanyIdForm] = useState('');
  const [savingCompanyId, setSavingCompanyId] = useState(false);
  const [testResult, setTestResult] = useState(null);
  const [testing, setTesting] = useState(false);
  const [transitioning, setTransitioning] = useState(false);
  const [reasonTarget, setReasonTarget] = useState(null);
  const [reasonText, setReasonText] = useState('');

  const openDetail = async (storeId) => {
    setDetailLoading(true);
    setTestResult(null);
    setReasonTarget(null);
    setReasonText('');
    setCompanyIdForm('');
    setSetup(null);
    try {
      // El avance del asistente es informativo: si falla, el detalle se muestra igual.
      const [data, setupData] = await Promise.all([
        getBackofficeStoreBillingApi(storeId),
        getStoreBillingSetupApi(storeId).catch(() => null),
      ]);
      setSetup(setupData);
      setDetail(data);
      setEnvTab(data.environment || 'SANDBOX');
    } catch (e) {
      notify('Error cargando el detalle de facturación: ' + e.message);
    } finally {
      setDetailLoading(false);
    }
  };

  // Tras cualquier cambio del local se vuelven a pedir sus pasos: informativo, si falla se conserva lo que ya se veía.
  const refreshSetup = async (storeId) => {
    try {
      setSetup(await getStoreBillingSetupApi(storeId));
    } catch {
      // el detalle sigue siendo válido sin el avance del asistente
    }
  };

  const closeDetail = () => {
    setDetail(null);
  };

  const handleSaveCompanyId = async (e) => {
    e.preventDefault();
    if (!detail) return;
    setSavingCompanyId(true);
    setTestResult(null);
    try {
      const updated = await updateBackofficeBillingCompanyIdApi(detail.storeId, envTab, companyIdForm.trim());
      setDetail(updated);
      setCompanyIdForm('');
      reloadRows();
      refreshSetup(detail.storeId);
    } catch (err) {
      notify('Error guardando el company.id: ' + err.message);
    } finally {
      setSavingCompanyId(false);
    }
  };

  const handleTestConnection = async () => {
    if (!detail) return;
    setTesting(true);
    setTestResult(null);
    try {
      setTestResult(await testBackofficeBillingConnectionApi(detail.storeId, envTab));
    } catch (err) {
      setTestResult({ success: false, environment: envTab, message: err.message });
    } finally {
      setTesting(false);
    }
  };

  const handleSwitchEnvironment = async (environment) => {
    if (!detail) return;
    const toSandbox = environment === 'SANDBOX';
    const ok = await confirm(
      toSandbox
        ? 'En el entorno de pruebas las facturas son de prueba: no tienen validez ante la DIAN y el local las verá marcadas como «Prueba». Úsalo solo para pruebas de la plataforma. Se le avisará al local.'
        : 'El local pasará a emitir facturas reales ante la DIAN. Necesita su empresa y un rango de facturas vigente en producción. Se le avisará al local.',
      {
        title: toSandbox ? '¿Pasar el local a pruebas?' : '¿Pasar el local a producción?',
        confirmText: toSandbox ? 'Pasar a pruebas' : 'Pasar a producción',
        danger: toSandbox,
      },
    );
    if (!ok) return;
    try {
      const updated = await switchBackofficeBillingEnvironmentApi(detail.storeId, environment);
      setDetail(updated);
      reloadRows();
      refreshSetup(detail.storeId);
    } catch (err) {
      notify('Error cambiando el entorno activo: ' + err.message);
    }
  };

  const handleTransition = async (targetStatus) => {
    if (!detail) return;
    if (REASON_REQUIRED.has(targetStatus) && reasonTarget !== targetStatus) {
      setReasonTarget(targetStatus);
      setReasonText('');
      return;
    }
    if (REASON_REQUIRED.has(targetStatus) && !reasonText.trim()) return;

    if (!REASON_REQUIRED.has(targetStatus)) {
      const ok = await confirm(`¿Cambiar el estado de facturación a "${STATUS_LABELS[targetStatus]}"?`, { danger: false });
      if (!ok) return;
    }

    setTransitioning(true);
    try {
      const updated = await transitionBackofficeBillingStatusApi(detail.storeId, targetStatus, reasonText.trim() || null);
      setDetail(updated);
      setReasonTarget(null);
      setReasonText('');
      reloadRows();
      refreshSetup(detail.storeId);
    } catch (err) {
      notify('Error cambiando la etapa: ' + err.message);
    } finally {
      setTransitioning(false);
    }
  };

  const storeName = (storeId) => storesById[storeId]?.name || `Local #${storeId}`;

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-black text-[#17171B] dark:text-white">Facturación Electrónica</h1>
          <p className="text-xs text-ink-soft font-medium">Habilitación DIAN por local: seguimiento, empresa en el proveedor y etapa del proceso</p>
        </div>
      </div>

      {errorMsg && (
        <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-xl text-xs font-bold flex items-center gap-2">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{errorMsg}</span>
        </div>
      )}

      <div className="bento-card p-6 space-y-4">
        <div className="flex items-center gap-2 flex-wrap">
          {STATUSES.map(s => (
            <button
              key={s}
              onClick={() => setStatusFilter(s)}
              className={`px-3 py-1.5 rounded-full text-[11px] font-bold cursor-pointer ${statusFilter === s ? 'bg-solid text-solid-ink' : 'bg-gray-100 dark:bg-white/10 text-gray-600 dark:text-gray-300'}`}
            >
              {STATUS_LABELS[s]}
            </button>
          ))}
        </div>

        {loading ? (
          <div className="py-12 text-center text-xs font-bold text-ink-muted">
            Consultando locales...
          </div>
        ) : rows.length === 0 ? (
          <div className="py-12 text-center space-y-3 bg-gray-50/50 dark:bg-white/5 rounded-2xl border border-dashed border-gray-200 dark:border-gray-700">
            <Receipt className="w-12 h-12 text-gray-300 dark:text-gray-600 mx-auto stroke-1" />
            <p className="text-xs font-bold text-gray-700 dark:text-gray-300">No hay locales en "{STATUS_LABELS[statusFilter]}"</p>
          </div>
        ) : (
          <div className="md:overflow-x-auto md:-mx-2">
            <table className="table-cards w-full text-xs md:min-w-[760px]">
              <thead>
                <tr className="text-left text-[10px] font-extrabold text-ink-muted uppercase">
                  <th className="px-2 py-2">Local</th>
                  <th className="px-2 py-2">Entorno Activo</th>
                  <th className="px-2 py-2 text-center">Sandbox</th>
                  <th className="px-2 py-2 text-center">Producción</th>
                  <th className="px-2 py-2">Rango Activo (S / P)</th>
                  <th className="px-2 py-2 text-right">Acciones</th>
                </tr>
              </thead>
              <tbody>
                {rows.map(r => (
                  <tr key={r.storeId} className="border-t border-line hover:bg-gray-50/60 dark:hover:bg-white/5">
                    <td data-label="" className="px-2 py-3">
                      <p className="font-extrabold text-ink">{storeName(r.storeId)}</p>
                      <p className="text-[10px] text-ink-muted">{storesById[r.storeId]?.email || '—'}</p>
                    </td>
                    <td data-label="Entorno Activo" className="px-2 py-3 font-semibold text-gray-600 dark:text-gray-300">{ENVIRONMENT_LABELS[r.environment] || r.environment}</td>
                    <td data-label="Sandbox" className="px-2 py-3 text-center">
                      {r.sandboxConfigured
                        ? <CheckCircle2 className="w-4 h-4 text-emerald-500 inline" />
                        : <XCircle className="w-4 h-4 text-gray-300 dark:text-gray-600 inline" />}
                    </td>
                    <td data-label="Producción" className="px-2 py-3 text-center">
                      {r.productionConfigured
                        ? <CheckCircle2 className="w-4 h-4 text-emerald-500 inline" />
                        : <XCircle className="w-4 h-4 text-gray-300 dark:text-gray-600 inline" />}
                    </td>
                    <td data-label="Rango Activo (S / P)" className="px-2 py-3 font-mono text-[11px] text-ink-soft">
                      {r.sandboxNumberingRangeId ?? '—'} / {r.productionNumberingRangeId ?? '—'}
                    </td>
                    <td data-label="Acciones" className="px-2 py-3 text-right">
                      <button
                        onClick={() => openDetail(r.storeId)}
                        className="px-3 py-1.5 bg-gray-100 dark:bg-white/10 hover:bg-gray-200 dark:hover:bg-white/20 text-gray-700 dark:text-gray-200 rounded-xl text-[11px] font-bold cursor-pointer"
                      >
                        Gestionar
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Detail Modal */}
      {(detail || detailLoading) && (
        <div className="fixed inset-0 bg-black/60 backdrop-blur-xs z-50 flex items-center justify-center p-4">
          <div className="bento-card max-w-2xl w-full bg-card p-6 rounded-3xl shadow-2xl space-y-5 max-h-[90vh] overflow-y-auto">
            {detailLoading || !detail ? (
              <div className="py-8 text-center text-xs font-bold text-ink-muted">Cargando...</div>
            ) : (
              <>
                <div className="flex items-center justify-between">
                  <div>
                    <h3 className="font-extrabold text-base text-ink">{storeName(detail.storeId)}</h3>
                    <span className={`inline-block mt-1 text-[10px] px-2 py-0.5 rounded-full font-extrabold ${STATUS_STYLES[detail.status]}`}>
                      {STATUS_LABELS[detail.status]}
                    </span>
                    {detail.statusReason && (
                      <p className="text-[11px] text-red-500 dark:text-red-400 font-semibold mt-1.5">Motivo: {detail.statusReason}</p>
                    )}
                  </div>
                  <button
                    onClick={closeDetail}
                    className="p-1.5 text-gray-400 hover:text-gray-700 dark:hover:text-white rounded-lg hover:bg-gray-100 dark:hover:bg-white/10 cursor-pointer"
                  >
                    <X className="w-5 h-5" />
                  </button>
                </div>

                {/* Avance del asistente del local (solo lectura) */}
                <div className="p-4 bg-gray-50/60 dark:bg-white/5 rounded-2xl border border-line space-y-4">
                  <h4 className="font-extrabold text-xs text-ink flex items-center gap-2">
                    <ListChecks className="w-3.5 h-3.5 text-brand" /> Avance de la habilitación
                  </h4>
                  {setup ? (
                    <>
                      <Stepper ariaLabel="Avance de la habilitación del local" steps={toStepperSteps(setup.steps)} />
                      {setup.steps?.filter((s) => s.state === 'ERROR' || s.state === 'CURRENT').map((s) => (
                        <p
                          key={s.key}
                          className={`text-[11px] font-semibold ${s.state === 'ERROR' ? 'text-red-600 dark:text-red-400' : 'text-ink-soft'}`}
                        >
                          {s.message}
                        </p>
                      ))}
                      {setup.profile?.saved
                        ? <FiscalSummary profile={setup.profile} />
                        : <p className="text-[11px] text-ink-muted">El local aún no ha guardado sus datos fiscales.</p>}
                    </>
                  ) : (
                    <p className="text-[11px] text-ink-muted">No pudimos consultar el avance del asistente de este local.</p>
                  )}
                </div>

                <DocumentQuotaPanel key={detail.storeId} storeId={detail.storeId} />

                {/* Etapa del proceso */}
                <div className="p-4 bg-gray-50/60 dark:bg-white/5 rounded-2xl border border-line space-y-3">
                  <h4 className="font-extrabold text-xs text-ink flex items-center gap-2">
                    <Clock className="w-3.5 h-3.5 text-brand" /> Etapa del proceso
                  </h4>

                  {reasonTarget && (
                    <div className="space-y-2">
                      <input
                        type="text"
                        value={reasonText}
                        onChange={e => setReasonText(e.target.value)}
                        placeholder={`Motivo para "${STATUS_LABELS[reasonTarget]}" (obligatorio)`}
                        className="w-full p-2.5 bg-white dark:bg-page border border-line rounded-xl text-[11px] text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                      />
                      <div className="flex gap-2">
                        <button
                          type="button"
                          onClick={() => { setReasonTarget(null); setReasonText(''); }}
                          className="flex-1 py-1.5 bg-white dark:bg-line text-gray-600 dark:text-gray-300 rounded-xl text-[11px] font-bold cursor-pointer border border-[#EAEAEA] dark:border-transparent"
                        >
                          Cancelar
                        </button>
                        <button
                          type="button"
                          disabled={!reasonText.trim() || transitioning}
                          onClick={() => handleTransition(reasonTarget)}
                          className="flex-1 py-1.5 bg-red-600 hover:bg-red-700 disabled:opacity-50 text-white rounded-xl text-[11px] font-extrabold cursor-pointer"
                        >
                          Confirmar {STATUS_LABELS[reasonTarget]}
                        </button>
                      </div>
                    </div>
                  )}

                  {!reasonTarget && (
                    <div className="flex flex-wrap gap-2">
                      {(TRANSITIONS[detail.status] || []).map(target => (
                        <button
                          key={target}
                          type="button"
                          disabled={transitioning}
                          onClick={() => handleTransition(target)}
                          className={`px-3 py-1.5 rounded-xl text-[11px] font-extrabold cursor-pointer disabled:opacity-50 flex items-center gap-1.5 ${
                            target === 'SUSPENDED'
                              ? 'bg-white dark:bg-line border border-red-200 dark:border-red-800/40 text-red-600 dark:text-red-400'
                              : 'bg-solid hover:bg-solid-hover text-solid-ink shadow-sm shadow-[#0A0A0A]/10'
                          }`}
                        >
                          {target === 'SUSPENDED' && <PauseCircle className="w-3.5 h-3.5" />}
                          {target === 'ACTIVE' && <CheckCircle2 className="w-3.5 h-3.5" />}
                          {STATUS_LABELS[target]}
                        </button>
                      ))}
                      {(TRANSITIONS[detail.status] || []).length === 0 && (
                        <p className="text-[11px] text-ink-muted">No hay transiciones disponibles desde este estado.</p>
                      )}
                    </div>
                  )}
                </div>

                {/* Entorno activo */}
                <div className="p-4 bg-gray-50/60 dark:bg-white/5 rounded-2xl border border-line space-y-3">
                  <h4 className="font-extrabold text-xs text-ink flex items-center gap-2">
                    <ArrowLeftRight className="w-3.5 h-3.5 text-brand" /> Entorno activo para facturar: <span className="text-brand">{ENVIRONMENT_LABELS[detail.environment] || detail.environment}</span>
                  </h4>
                  <div className="flex gap-2">
                    {['SANDBOX', 'PRODUCTION'].map(env => (
                      <button
                        key={env}
                        type="button"
                        disabled={detail.environment === env}
                        onClick={() => handleSwitchEnvironment(env)}
                        className="flex-1 py-1.5 bg-white dark:bg-line border border-[#EAEAEA] dark:border-transparent disabled:opacity-40 text-gray-700 dark:text-gray-200 rounded-xl text-[11px] font-bold cursor-pointer"
                      >
                        Usar {ENVIRONMENT_LABELS[env].toLowerCase()}
                      </button>
                    ))}
                  </div>
                </div>

                {/* Avanzado: el asistente crea la empresa sola; cargar el company.id a mano es la excepción. */}
                <details className="group p-4 bg-gray-50/60 dark:bg-white/5 rounded-2xl border border-line">
                  <summary className="font-extrabold text-xs text-ink flex items-center gap-2 cursor-pointer list-none">
                    <Key className="w-3.5 h-3.5 text-brand" /> Avanzado: empresa en el proveedor (company.id)
                    <ChevronDown className="w-3.5 h-3.5 ml-auto transition-transform group-open:rotate-180" />
                  </summary>
                  <div className="space-y-3 pt-3">
                  <p className="text-[11px] text-ink-muted">El asistente del local registra su empresa solo. Úsalo únicamente si hay que corregir el company.id a mano.</p>

                  <div className="flex gap-2">
                    {['SANDBOX', 'PRODUCTION'].map(env => (
                      <button
                        key={env}
                        type="button"
                        onClick={() => { setEnvTab(env); setCompanyIdForm(''); setTestResult(null); }}
                        className={`px-3 py-1.5 rounded-full text-[11px] font-bold cursor-pointer ${envTab === env ? 'bg-solid text-solid-ink' : 'bg-white dark:bg-white/10 text-gray-600 dark:text-gray-300'}`}
                      >
                        {ENVIRONMENT_LABELS[env]} {env === 'SANDBOX' ? (detail.sandboxCompanyIdConfigured ? '✓' : '') : (detail.productionCompanyIdConfigured ? '✓' : '')}
                      </button>
                    ))}
                  </div>

                  <form onSubmit={handleSaveCompanyId} className="space-y-2 text-xs">
                    <div>
                      <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1">company.id de la empresa en Alegra:</label>
                      <input
                        type="text"
                        value={companyIdForm}
                        required
                        maxLength={64}
                        onChange={e => setCompanyIdForm(e.target.value)}
                        placeholder={(envTab === 'SANDBOX' ? detail.sandboxCompanyIdConfigured : detail.productionCompanyIdConfigured)
                          ? 'Ya cargado: escribe uno nuevo para reemplazarlo'
                          : 'Identificador de la empresa asociada'}
                        className="w-full p-2.5 bg-white dark:bg-page border border-line rounded-xl text-[11px] text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                      />
                    </div>

                    {testResult && (
                      <div className={`p-2.5 rounded-xl text-[11px] font-bold flex items-center gap-2 ${
                        testResult.success
                          ? 'bg-emerald-50 dark:bg-emerald-950/30 text-emerald-600 dark:text-emerald-400 border border-emerald-200 dark:border-emerald-800/40'
                          : 'bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40'
                      }`}>
                        {testResult.success ? <CheckCircle2 className="w-3.5 h-3.5 shrink-0" /> : <XCircle className="w-3.5 h-3.5 shrink-0" />}
                        <span>{testResult.message}</span>
                      </div>
                    )}

                    <div className="flex gap-2 pt-1">
                      <button
                        type="button"
                        onClick={handleTestConnection}
                        disabled={testing}
                        className="flex-1 py-2 bg-white dark:bg-line border border-[#EAEAEA] dark:border-transparent disabled:opacity-50 text-gray-700 dark:text-gray-200 rounded-xl text-[11px] font-bold cursor-pointer flex items-center justify-center gap-1.5"
                      >
                        {testing ? <RefreshCw className="w-3.5 h-3.5 animate-spin" /> : <Wifi className="w-3.5 h-3.5" />}
                        Probar Conexión
                      </button>
                      <button
                        type="submit"
                        disabled={savingCompanyId}
                        className="flex-1 py-2 bg-solid hover:bg-solid-hover disabled:opacity-50 text-solid-ink rounded-xl text-[11px] font-extrabold cursor-pointer shadow-sm shadow-[#0A0A0A]/10"
                      >
                        {savingCompanyId ? 'Guardando...' : `Guardar company.id de ${ENVIRONMENT_LABELS[envTab].toLowerCase()}`}
                      </button>
                    </div>
                  </form>
                  </div>
                </details>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
