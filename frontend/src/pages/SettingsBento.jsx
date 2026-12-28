import React, { useState, useRef } from 'react';
import { Link } from 'react-router-dom';
import useLoad from '../hooks/useLoad';
import { Save, Store, Key, AlertCircle, ImagePlus, Mail, Phone, MapPin, Hash, Globe, IdCard, FileText } from 'lucide-react';
import { getSettingsApi, updateSettingsApi, uploadCompanyLogoApi } from '../services/settingsApi';
import { getOwnStoreApi, updateOwnStoreApi } from '../services/storesApi';
import usePermissions from '../hooks/usePermissions';
import BrochureManager from '../components/settings/BrochureManager';
import PosPreferenceCard from '../components/settings/PosPreferenceCard';
import PosImagesCard from '../components/settings/PosImagesCard';
import PosDiscountCard from '../components/settings/PosDiscountCard';

const EMPTY_CONFIG = { businessName: '', taxId: '', address: '', phone: '', email: '', logoUrl: '', ticketFooter: '' };
const EMPTY_STORE_FORM = { name: '', phone: '', website: '', address: '', taxId: '' };

const STORE_STATUS_LABELS = {
  ACTIVE: 'Activo',
  INACTIVE: 'Inactivo',
  PENDING_VERIFICATION: 'Pend. Verificación',
  SUSPENDED: 'Suspendido',
  REJECTED: 'Rechazado',
};

const STORE_STATUS_STYLES = {
  ACTIVE: 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 border border-emerald-500/20',
  INACTIVE: 'bg-gray-100 dark:bg-white/10 text-gray-600 dark:text-gray-300',
  PENDING_VERIFICATION: 'bg-amber-100 dark:bg-amber-500/20 text-amber-700 dark:text-amber-400 border border-amber-500/20',
  SUSPENDED: 'bg-red-100 dark:bg-red-500/20 text-red-600 dark:text-red-400 border border-red-500/20',
  REJECTED: 'bg-red-100 dark:bg-red-500/20 text-red-600 dark:text-red-400 border border-red-500/20',
};

export default function SettingsBento() {
  // El SUPERVISOR solo consulta: GET /settings le está permitido, pero editar y el registro legal (/stores/me) son del ADMINISTRATOR.
  const { isAdmin } = usePermissions();
  const [saved, setSaved] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');
  const [uploadingLogo, setUploadingLogo] = useState(false);
  const [logoNotice, setLogoNotice] = useState('');
  const [configDraft, setConfigDraft] = useState(null);
  const logoInputRef = useRef(null);

  const [storeFormDraft, setStoreFormDraft] = useState(null);
  const [storeStatusDraft, setStoreStatusDraft] = useState(null);
  const [storeSaved, setStoreSaved] = useState(false);
  const [storeErrorMsg, setStoreErrorMsg] = useState('');

  // Lo cargado del servidor es la base; lo que el usuario edita queda en el borrador y lo tapa.
  const { data: loaded, loading } = useLoad(
    async () => {
      const [settings, store] = await Promise.all([
        getSettingsApi().catch((e) => {
          console.warn('Cargando valores por defecto de configuración:', e);
          return null;
        }),
        isAdmin
          ? getOwnStoreApi().catch((e) => {
              console.warn('Error cargando el registro legal del local:', e);
              return null;
            })
          : null,
      ]);
      return { settings, store };
    },
    [isAdmin],
    { initial: { settings: null, store: null } },
  );
  const loadedConfig = loaded.settings?.businessName
    ? {
        businessName: loaded.settings.businessName || '',
        taxId: loaded.settings.taxId || '',
        address: loaded.settings.address || '',
        phone: loaded.settings.phone || '',
        email: loaded.settings.email || '',
        logoUrl: loaded.settings.logoUrl || '',
        ticketFooter: loaded.settings.ticketFooter || '',
      }
    : EMPTY_CONFIG;
  const loadedStoreForm = loaded.store
    ? {
        name: loaded.store.name || '',
        phone: loaded.store.phone || '',
        website: loaded.store.website || '',
        address: loaded.store.address || '',
        taxId: loaded.store.taxId || '',
      }
    : EMPTY_STORE_FORM;
  const config = configDraft ?? loadedConfig;
  const storeForm = storeFormDraft ?? loadedStoreForm;
  const storeStatus = storeStatusDraft ?? loaded.store?.status ?? null;
  const setConfig = (update) => setConfigDraft(typeof update === 'function' ? update(config) : update);
  const setStoreForm = setStoreFormDraft;
  const setStoreStatus = setStoreStatusDraft;

  const handleSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    try {
      await updateSettingsApi(config);
      setSaved(true);
      setTimeout(() => setSaved(false), 3000);
    } catch (err) {
      setErrorMsg(err.message || 'Error guardando la configuración. Intenta nuevamente.');
    }
  };

  const handleStoreSubmit = async (e) => {
    e.preventDefault();
    setStoreErrorMsg('');
    try {
      const updated = await updateOwnStoreApi(storeForm);
      setStoreStatus(updated.status);
      setStoreSaved(true);
      setTimeout(() => setStoreSaved(false), 3000);
    } catch (err) {
      setStoreErrorMsg(err.message || 'Error guardando el registro legal del local. Intenta nuevamente.');
    }
  };

  const handleLogoChange = async (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setErrorMsg('');
    setLogoNotice('');
    setUploadingLogo(true);
    try {
      const result = await uploadCompanyLogoApi(file);
      setConfig(prev => ({ ...prev, logoUrl: result.logoUrl }));
      setLogoNotice(result.message || '');
    } catch (err) {
      setErrorMsg(err.message || 'Error al subir el logo. Intenta nuevamente.');
    } finally {
      setUploadingLogo(false);
    }
  };

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h1 className="text-2xl font-black text-ink">Configuración</h1>
        <p className="text-xs text-ink-soft font-medium">Nombre, logo y datos de contacto de tu negocio</p>
        {!isAdmin && (
          <p className="mt-2 text-[11px] text-ink-muted font-semibold">Solo lectura: solo el administrador del local puede modificar estos datos.</p>
        )}
      </div>

      {loading ? (
        <div className="py-12 text-center text-xs font-bold text-ink-muted">
          Consultando configuración...
        </div>
      ) : (
        <div className="space-y-8">
          {isAdmin && <PosPreferenceCard />}
          {isAdmin && <PosImagesCard />}
          {isAdmin && <PosDiscountCard />}

          {/* Registro legal del local (solo ADMINISTRATOR: /stores/me) */}
          {isAdmin && (
          <form onSubmit={handleStoreSubmit} className="space-y-6">
            <div className="flex items-center justify-between">
              <h2 className="font-black text-sm text-ink uppercase tracking-wide">Registro Legal del Local</h2>
              <div className="flex items-center gap-2">
                {storeStatus && (
                  <span className={`text-[10px] px-2.5 py-1 rounded-full font-extrabold ${STORE_STATUS_STYLES[storeStatus] || ''}`}>
                    {STORE_STATUS_LABELS[storeStatus] || storeStatus}
                  </span>
                )}
                {storeSaved && (
                  <span className="px-3 py-1 bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 rounded-2xl text-xs font-extrabold border border-emerald-500/20">
                    ¡Guardado!
                  </span>
                )}
              </div>
            </div>

            {storeErrorMsg && (
              <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-2xl text-xs font-bold flex items-center gap-2">
                <AlertCircle className="w-4 h-4 shrink-0" />
                <span>{storeErrorMsg}</span>
              </div>
            )}

            <div className="bento-card p-6 space-y-4">
              <p className="text-[11px] text-ink-muted font-semibold">
                Son los datos con los que registraste tu local en la plataforma (verificación y trámites). No aparecen en tus facturas:
                lo que ven tus clientes se configura más abajo, en «Datos de facturas y tickets». El correo y el estado de verificación solo puede cambiarlos nuestro equipo.
              </p>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
                <div>
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1">Nombre del Local:</label>
                  <input
                    type="text"
                    value={storeForm.name}
                    onChange={e => setStoreForm({ ...storeForm, name: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                    required
                  />
                </div>
                <div>
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 flex items-center gap-1.5">
                    <Phone className="w-3.5 h-3.5" /> Teléfono:
                  </label>
                  <input
                    type="text"
                    value={storeForm.phone}
                    onChange={e => setStoreForm({ ...storeForm, phone: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                  />
                </div>
                <div className="md:col-span-2">
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 flex items-center gap-1.5">
                    <MapPin className="w-3.5 h-3.5" /> Dirección:
                  </label>
                  <input
                    type="text"
                    value={storeForm.address}
                    onChange={e => setStoreForm({ ...storeForm, address: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                  />
                </div>
                <div>
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 flex items-center gap-1.5">
                    <IdCard className="w-3.5 h-3.5" /> NIT / Tax ID:
                  </label>
                  <input
                    type="text"
                    value={storeForm.taxId}
                    onChange={e => setStoreForm({ ...storeForm, taxId: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-mono font-bold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                  />
                </div>
                <div>
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 flex items-center gap-1.5">
                    <Globe className="w-3.5 h-3.5" /> Sitio Web:
                  </label>
                  <input
                    type="text"
                    value={storeForm.website}
                    onChange={e => setStoreForm({ ...storeForm, website: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                  />
                </div>
              </div>

              <button
                type="submit"
                className="w-full py-3 bg-solid hover:bg-black dark:bg-line dark:hover:bg-line-strong text-white font-extrabold text-xs rounded-2xl flex items-center justify-center gap-2 cursor-pointer transition-colors"
              >
                <Save className="w-4 h-4" /> Guardar Registro Legal
              </button>
            </div>
          </form>
          )}

          {/* Ajustes operativos / de facturación */}
          <form onSubmit={handleSubmit} className="space-y-6">
            <fieldset disabled={!isAdmin} className="space-y-6 min-w-0">
            <div className="flex items-center justify-between">
              <h2 className="font-black text-sm text-ink uppercase tracking-wide">Datos de Facturas y Tickets</h2>
              {saved && (
                <span className="px-3.5 py-1.5 bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 rounded-2xl text-xs font-extrabold border border-emerald-500/20 animate-in fade-in">
                  ¡Configuración guardada!
                </span>
              )}
            </div>

            {errorMsg && (
              <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-2xl text-xs font-bold flex items-center gap-2">
                <AlertCircle className="w-4 h-4 shrink-0" />
                <span>{errorMsg}</span>
              </div>
            )}

            <p className="text-[11px] text-ink-muted font-semibold">
              Estos datos son los que ven tus clientes en facturas, tickets y reportes.
            </p>

            {/* Identidad del negocio */}
            <div className="bento-card p-6 space-y-4">
              <h3 className="font-extrabold text-sm text-ink flex items-center gap-2">
                <Store className="w-4 h-4 text-brand dark:text-brand" /> Identidad del Negocio
              </h3>

              <div className="flex items-center gap-4">
                <div className="w-16 h-16 rounded-2xl bg-page border border-line flex items-center justify-center overflow-hidden shrink-0">
                  {config.logoUrl ? (
                    <img src={config.logoUrl} alt="Logo del negocio" className="w-full h-full object-cover" />
                  ) : (
                    <ImagePlus className="w-6 h-6 text-gray-300 dark:text-gray-600" />
                  )}
                </div>
                <div className="space-y-1.5">
                  {isAdmin && (
                  <button
                    type="button"
                    disabled={uploadingLogo}
                    onClick={() => logoInputRef.current?.click()}
                    className="px-3.5 py-2 bg-gray-100 dark:bg-white/10 hover:bg-gray-200 dark:hover:bg-white/20 disabled:opacity-50 text-gray-700 dark:text-gray-200 rounded-2xl text-xs font-bold cursor-pointer"
                  >
                    {uploadingLogo ? 'Subiendo...' : config.logoUrl ? 'Cambiar logo' : 'Subir logo'}
                  </button>
                  )}
                  <p className="text-[10px] text-ink-muted font-semibold">PNG o JPG, máx. 200 KB y 300×300 px. Se usa en facturas y reportes.</p>
                  {logoNotice && <p className="text-[10px] text-emerald-600 dark:text-emerald-400 font-semibold">{logoNotice}</p>}
                  <input ref={logoInputRef} type="file" accept="image/png,image/jpeg" className="hidden" onChange={handleLogoChange} />
                </div>
              </div>

              <div>
                <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 text-xs">Nombre Comercial:</label>
                <input
                  type="text"
                  value={config.businessName}
                  onChange={e => setConfig({ ...config, businessName: e.target.value })}
                  className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-xs text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                  required
                />
              </div>
            </div>

            {/* Contacto y ubicación */}
            <div className="bento-card p-6 space-y-4">
              <h3 className="font-extrabold text-sm text-ink flex items-center gap-2">
                <MapPin className="w-4 h-4 text-brand dark:text-brand" /> Contacto y Ubicación
              </h3>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
                <div>
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 flex items-center gap-1.5">
                    <Mail className="w-3.5 h-3.5" /> Correo Electrónico:
                  </label>
                  <input
                    type="email"
                    value={config.email}
                    onChange={e => setConfig({ ...config, email: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                  />
                </div>
                <div>
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 flex items-center gap-1.5">
                    <Phone className="w-3.5 h-3.5" /> Teléfono:
                  </label>
                  <input
                    type="text"
                    value={config.phone}
                    onChange={e => setConfig({ ...config, phone: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                    required
                  />
                </div>
                <div className="md:col-span-2">
                  <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1 flex items-center gap-1.5">
                    <MapPin className="w-3.5 h-3.5" /> Dirección Física:
                  </label>
                  <input
                    type="text"
                    value={config.address}
                    onChange={e => setConfig({ ...config, address: e.target.value })}
                    className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                    required
                  />
                </div>
              </div>
            </div>

            {/* Datos fiscales */}
            <div className="bento-card p-6 space-y-4">
              <h3 className="font-extrabold text-sm text-ink flex items-center gap-2">
                <Hash className="w-4 h-4 text-brand dark:text-brand" /> Datos Fiscales
              </h3>
              <div className="text-xs">
                <label className="font-bold text-gray-700 dark:text-gray-300 block mb-1">NIT / Cédula Fiscal:</label>
                <input
                  type="text"
                  value={config.taxId}
                  onChange={e => setConfig({ ...config, taxId: e.target.value })}
                  className="w-full p-2.5 bg-page border border-line rounded-2xl font-mono font-bold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
                  required
                />
              </div>
            </div>

            {/* Pie del tiquete */}
            <div className="bento-card p-6 space-y-3">
              <h3 className="font-extrabold text-sm text-ink flex items-center gap-2">
                <FileText className="w-4 h-4 text-brand" /> Pie del Tiquete
              </h3>
              <label htmlFor="ticket-footer" className="font-bold text-gray-700 dark:text-gray-300 block text-xs">
                Mensaje al final del tiquete:
              </label>
              <textarea
                id="ticket-footer"
                rows={6}
                maxLength={600}
                value={config.ticketFooter}
                onChange={e => setConfig({ ...config, ticketFooter: e.target.value })}
                placeholder="¡Gracias por su compra!"
                className="w-full p-2.5 bg-page border border-line rounded-2xl font-semibold text-xs text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
              />
              <p className="text-[10px] text-ink-muted font-semibold">
                Aquí puedes poner la leyenda legal de tu negocio, el vendedor o tu página web. Se imprime tal cual, con sus saltos de línea ({config.ticketFooter.length}/600).
                Si lo dejas vacío, se imprime «¡Gracias por su compra!».
              </p>
            </div>

            {/* Facturación electrónica: la empresa del local en el proveedor (company.id) la carga el SUPER_ADMIN
                (ver backend/docs/modules/billing/spec.md, RN-BILL-005) — el admin del local nunca la
                ve ni la envía. El estado de habilitación y los rangos DIAN se gestionan en Facturación DIAN. */}
            <div className="bento-card p-6 space-y-3">
              <h3 className="font-extrabold text-sm text-ink flex items-center gap-2">
                <Key className="w-4 h-4 text-brand dark:text-brand" /> Facturación Electrónica DIAN
              </h3>
              <p className="text-xs text-ink-soft font-medium">
                El estado de habilitación y los rangos de numeración DIAN de tu local se gestionan desde{' '}
                <Link to="/invoicing" className="text-brand font-bold underline">Facturación DIAN → Habilitación DIAN</Link>.
              </p>
            </div>

            </fieldset>

            {isAdmin && (
            <button
              type="submit"
              className="w-full py-3.5 bg-solid hover:bg-solid-hover text-solid-ink font-extrabold text-xs rounded-2xl flex items-center justify-center gap-2 shadow-lg shadow-[#0A0A0A]/10 cursor-pointer transition-all active:scale-[0.99]"
            >
              <Save className="w-4 h-4" /> Guardar Datos de Facturas y Tickets
            </button>
            )}
          </form>

          {/* Catálogo / brochure: archivos en R2 y página pública del local (solo ADMINISTRATOR) */}
          {isAdmin && <BrochureManager />}
        </div>
      )}
    </div>
  );
}
