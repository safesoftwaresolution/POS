import React, { useState, useEffect, lazy, Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate, useLocation } from 'react-router-dom';
import useAutoRefresh from './hooks/useAutoRefresh';
import useLoad from './hooks/useLoad';
import { AuthProvider } from './context/AuthContext';
import useAuth from './hooks/useAuth';
import usePermissions from './hooks/usePermissions';
import useUnreadNotifications from './hooks/useUnreadNotifications';
import useStoreTemplate from './hooks/useStoreTemplate';
import { homePathFor, isPathHiddenForRole } from './utils/roleHome';
import { ThemeProvider } from './context/ThemeContext';
import { ModalProvider } from './context/ModalContext';
import { StoreTemplateProvider } from './context/StoreTemplateContext';
import { BusinessProvider } from './context/BusinessContext';
import { getOwnStoreApi, getOwnStoreStatusApi } from './services/storesApi';
import { STORE_NOT_ACTIVE_EVENT } from './services/http';

import Sidebar from './components/layout/Sidebar';
import Header from './components/layout/Header';
import SubscriptionBanner from './components/layout/SubscriptionBanner';
import BackofficeSidebar from './components/backoffice/Sidebar';
import BackofficeHeader from './components/backoffice/Header';
import PageErrorBoundary from './components/PageErrorBoundary';

import LoginBento from './pages/LoginBento';
import RegisterBento from './pages/RegisterBento';
import VerifyEmailBento from './pages/VerifyEmailBento';
import ForgotPasswordBento from './pages/ForgotPasswordBento';
import ResetPasswordBento from './pages/ResetPasswordBento';
import PendingStoreReviewBento from './pages/PendingStoreReviewBento';

const StoreOnboardingBento = lazy(() => import('./pages/onboarding/StoreOnboardingBento'));
const DashboardBento = lazy(() => import('./pages/DashboardBento'));
const POSBento = lazy(() => import('./pages/POSBento'));
const InventoryBento = lazy(() => import('./pages/InventoryBento'));
const ProductsBento = lazy(() => import('./pages/ProductsBento'));
const ServicesBento = lazy(() => import('./pages/ServicesBento'));
const CombosBento = lazy(() => import('./pages/CombosBento'));
const AppointmentsBento = lazy(() => import('./pages/AppointmentsBento'));
const CustomersBento = lazy(() => import('./pages/CustomersBento'));
const CreditBento = lazy(() => import('./pages/CreditBento'));
const InvoicingBento = lazy(() => import('./pages/InvoicingBento'));
const SalesBento = lazy(() => import('./pages/SalesBento'));
const CashBento = lazy(() => import('./pages/CashBento'));
const FinanceBento = lazy(() => import('./pages/FinanceBento'));
const SettingsBento = lazy(() => import('./pages/SettingsBento'));
const UsersBento = lazy(() => import('./pages/UsersBento'));
const PlanBento = lazy(() => import('./pages/PlanBento'));
const LegalPage = lazy(() => import('./pages/public/LegalPage'));
const SupportPage = lazy(() => import('./pages/public/SupportPage'));
const BrochurePage = lazy(() => import('./pages/public/BrochurePage'));
const BusinessBento = lazy(() => import('./pages/BusinessBento'));
const MyInventoryBento = lazy(() => import('./pages/MyInventoryBento'));
const StoresBento = lazy(() => import('./pages/backoffice/StoresBento'));
const BillingBento = lazy(() => import('./pages/backoffice/BillingBento'));
const CategoriesBento = lazy(() => import('./pages/backoffice/CategoriesBento'));
const ProductCategoriesBento = lazy(() => import('./pages/backoffice/ProductCategoriesBento'));
const ServiceCategoriesBento = lazy(() => import('./pages/backoffice/ServiceCategoriesBento'));
const ParametersBento = lazy(() => import('./pages/backoffice/ParametersBento'));
const LegalDocumentsBento = lazy(() => import('./pages/backoffice/LegalDocumentsBento'));
const SupportTicketsBento = lazy(() => import('./pages/backoffice/SupportTicketsBento'));
const StaffBento = lazy(() => import('./pages/backoffice/StaffBento'));
const OnboardingBento = lazy(() => import('./pages/backoffice/OnboardingBento'));
const StoreAuditBento = lazy(() => import('./pages/backoffice/StoreAuditBento'));
const ActivityBento = lazy(() => import('./pages/backoffice/ActivityBento'));
const UsersDirectoryBento = lazy(() => import('./pages/backoffice/UsersDirectoryBento'));
const StatsBento = lazy(() => import('./pages/backoffice/StatsBento'));
const BusinessesBento = lazy(() => import('./pages/backoffice/BusinessesBento'));
const PlansBento = lazy(() => import('./pages/backoffice/PlansBento'));
const PlanRequestsBento = lazy(() => import('./pages/backoffice/PlanRequestsBento'));

// Las páginas se cargan bajo demanda: el bundle inicial solo trae login, registro y los layouts.
function PageFallback() {
  return <div className="py-24 text-center text-xs font-bold text-ink-muted">Cargando...</div>;
}

/**
 * Restringe una ruta a ciertos roles. El backend ya responde 403, pero sin esto el usuario
 * llegaba a ver la pantalla vacía escribiendo la URL a mano.
 */
function RequireRole({ roles, children }) {
  const { user } = useAuth();
  return roles.includes(user?.role) ? children : <Navigate to={homePathFor(user?.role)} replace />;
}

/** Oculta una ruta a los roles a los que `roleHome` se la quita (hoy: el vendedor no abre el dashboard ni la facturación). */
function HideForRole({ path, children }) {
  const { user } = useAuth();
  return isPathHiddenForRole(user?.role, path) ? <Navigate to={homePathFor(user?.role)} replace /> : children;
}

/**
 * Restringe una ruta a los locales cuya plantilla habilita la función (p. ej. `appointments`). El backend responde 403
 * al resto; esto evita ver la pantalla vacía escribiendo la URL. Mientras la plantilla carga no redirige.
 */
function RequireFeature({ feature, children }) {
  const { features, loading } = useStoreTemplate();
  if (loading) return null;
  return features[feature] ? children : <Navigate to="/" replace />;
}

/** El local puede apagar el punto de venta en Configuración; mientras carga no redirige. */
function RequirePos({ children }) {
  const { showPos, loading } = useStoreTemplate();
  if (loading) return null;
  return showPos ? children : <Navigate to="/" replace />;
}

/** Una sucursal usa el plan del local principal: no tiene pantalla de planes. */
function RequireOwnPlan({ children }) {
  const { inheritsPlan, loading } = useStoreTemplate();
  if (loading) return null;
  return inheritsPlan ? <Navigate to="/" replace /> : children;
}

/**
 * Mientras el local no esté ACTIVE, bloquea el POS para cualquier rol del local y muestra su estado (el backend
 * responde 403 `StoreNotActive` al resto de la API). El ADMINISTRATOR ve su local completo para corregirlo; el
 * resto del personal solo su estado (`/stores/me` es solo para el administrador).
 */
function RequireActiveStore({ canManage, children }) {
  const { data: store, loading, error, reload, setData } = useLoad(
    canManage ? getOwnStoreApi : getOwnStoreStatusApi,
    [canManage],
  );

  // Mientras el local no está activo, consulta su estado cada cierto tiempo: al aprobarse, el POS se
  // abre solo sin que la persona tenga que recargar.
  useAutoRefresh(reload, 15000, Boolean(error) || (Boolean(store) && store.status !== 'ACTIVE'));

  // Si el local deja de estar activo mientras se trabaja, la primera respuesta 403 lo detecta.
  useEffect(() => {
    const onNotActive = () => reload();
    window.addEventListener(STORE_NOT_ACTIVE_EVENT, onNotActive);
    return () => window.removeEventListener(STORE_NOT_ACTIVE_EVENT, onNotActive);
  }, [reload]);

  if (loading) {
    return null;
  }
  if (error || !store || store.status !== 'ACTIVE') {
    return (
      <PendingStoreReviewBento
        store={store}
        loadError={Boolean(error) || !store}
        canManage={canManage}
        onRetry={() => reload({ silent: false })}
        onStoreChange={setData}
      />
    );
  }
  return children;
}

function ProtectedLayout() {
  const { isAuthenticated, user } = useAuth();
  const [mobileSidebarOpen, setMobileSidebarOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(() => {
    return localStorage.getItem('pos_sidebar_collapsed') === 'true';
  });

  const toggleSidebarCollapse = () => {
    setSidebarCollapsed(prev => {
      const next = !prev;
      localStorage.setItem('pos_sidebar_collapsed', next ? 'true' : 'false');
      return next;
    });
  };

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (user?.role === 'SUPER_ADMIN') {
    return <Navigate to="/backoffice" replace />;
  }

  if (user?.role === 'ADMINISTRATOR' && !user?.storeId) {
    return <Navigate to="/onboarding/store" replace />;
  }

  return (
    <BusinessProvider>
      <RequireActiveStore canManage={user?.role === 'ADMINISTRATOR'}>
        <ProtectedLayoutContent
          mobileSidebarOpen={mobileSidebarOpen}
          setMobileSidebarOpen={setMobileSidebarOpen}
          sidebarCollapsed={sidebarCollapsed}
          toggleSidebarCollapse={toggleSidebarCollapse}
        />
      </RequireActiveStore>
    </BusinessProvider>
  );
}

function ProtectedLayoutContent({ mobileSidebarOpen, setMobileSidebarOpen, sidebarCollapsed, toggleSidebarCollapse }) {
  // Una sola consulta periódica compartida por la barra lateral y la cabecera.
  // El vendedor no ve notificaciones: ni las consulta cada 45 s.
  const { canSeeNotifications } = usePermissions();
  const [unreadCount, setUnreadCount] = useUnreadNotifications(canSeeNotifications);
  // El POS ocupa exactamente la ventana en desktop: la cabecera y el banner toman su alto y la página el resto.
  const fitsViewport = useLocation().pathname === '/pos';
  return (
    <StoreTemplateProvider>
    <div className="min-h-screen bg-page text-ink flex transition-colors duration-300">
      {/* Expandable / Collapsible Sidebar */}
      <Sidebar
        isOpen={mobileSidebarOpen}
        onClose={() => setMobileSidebarOpen(false)}
        isCollapsed={sidebarCollapsed}
        onToggleCollapse={toggleSidebarCollapse}
        unreadCount={unreadCount}
      />

      {/* Main Workspace Area with Dynamic Padding (lg:pl-20 or lg:pl-64) */}
      <div className={`pl-0 transition-all duration-300 flex-1 flex flex-col min-w-0 ${
        sidebarCollapsed ? 'lg:pl-20' : 'lg:pl-64'
      } ${fitsViewport ? 'lg:h-screen' : ''}`}>
        <Header
          unreadCount={unreadCount}
          setUnreadCount={setUnreadCount}
          onToggleMobileMenu={() => setMobileSidebarOpen(prev => !prev)}
        />

        <SubscriptionBanner />

        <main className={`p-4 sm:p-6 lg:p-8 flex-1 ${fitsViewport ? 'lg:relative lg:min-h-0' : ''}`}>
          <PageErrorBoundary>
          <Suspense fallback={<PageFallback />}>
          <Routes>
            <Route path="/" element={<HideForRole path="/"><DashboardBento /></HideForRole>} />
            <Route path="/pos" element={<RequirePos><POSBento /></RequirePos>} />
            <Route path="/inventory" element={<HideForRole path="/inventory"><InventoryBento /></HideForRole>} />
            <Route path="/suppliers" element={<Navigate to="/inventory?tab=suppliers" replace />} />
            <Route path="/products" element={<HideForRole path="/products"><ProductsBento /></HideForRole>} />
            {/* El catálogo (GET /services) lo ven los roles de encargado; el vendedor cobra servicios desde el POS. */}
            <Route path="/services" element={<HideForRole path="/services"><ServicesBento /></HideForRole>} />
            <Route path="/combos" element={<RequireRole roles={['ADMINISTRATOR']}><CombosBento /></RequireRole>} />
            <Route path="/appointments" element={<RequireFeature feature="appointments"><AppointmentsBento /></RequireFeature>} />
            <Route path="/customers" element={<CustomersBento />} />
            <Route path="/credit" element={<CreditBento />} />
            <Route path="/invoicing" element={<HideForRole path="/invoicing"><InvoicingBento /></HideForRole>} />
            <Route path="/sales" element={<SalesBento />} />
            <Route path="/cash" element={<RequireRole roles={['ADMINISTRATOR', 'SUPERVISOR', 'SELLER']}><CashBento /></RequireRole>} />
            <Route path="/finance" element={<RequireRole roles={['ADMINISTRATOR']}><FinanceBento /></RequireRole>} />
            <Route path="/reports" element={<Navigate to="/" replace />} />
            <Route path="/returns" element={<Navigate to="/inventory?tab=returns" replace />} />
            {/* Solo el dueño de un negocio con sucursales; para el resto la pantalla explica que no aplica. */}
            <Route path="/business" element={<RequireRole roles={['ADMINISTRATOR']}><BusinessBento /></RequireRole>} />
            <Route path="/users" element={<RequireRole roles={['ADMINISTRATOR']}><UsersBento /></RequireRole>} />
            <Route path="/my-inventory" element={<RequireRole roles={['ADMINISTRATOR']}><MyInventoryBento /></RequireRole>} />
            <Route path="/plan" element={<RequireRole roles={['ADMINISTRATOR']}><RequireOwnPlan><PlanBento /></RequireOwnPlan></RequireRole>} />
            <Route path="/settings" element={<RequireRole roles={['ADMINISTRATOR', 'SUPERVISOR']}><SettingsBento /></RequireRole>} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
          </Suspense>
          </PageErrorBoundary>
        </main>
      </div>
    </div>
    </StoreTemplateProvider>
  );
}

function BackofficeProtectedLayout() {
  const { isAuthenticated, user } = useAuth();
  const [mobileSidebarOpen, setMobileSidebarOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(() => {
    return localStorage.getItem('pos_backoffice_sidebar_collapsed') === 'true';
  });

  const toggleSidebarCollapse = () => {
    setSidebarCollapsed(prev => {
      const next = !prev;
      localStorage.setItem('pos_backoffice_sidebar_collapsed', next ? 'true' : 'false');
      return next;
    });
  };

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (user?.role !== 'SUPER_ADMIN') {
    return <Navigate to="/" replace />;
  }

  return (
    <div className="min-h-screen bg-page text-ink flex transition-colors duration-300">
      <BackofficeSidebar
        isOpen={mobileSidebarOpen}
        onClose={() => setMobileSidebarOpen(false)}
        isCollapsed={sidebarCollapsed}
        onToggleCollapse={toggleSidebarCollapse}
      />

      <div className={`pl-0 transition-all duration-300 flex-1 flex flex-col min-w-0 ${
        sidebarCollapsed ? 'lg:pl-20' : 'lg:pl-64'
      }`}>
        <BackofficeHeader
          onToggleMobileMenu={() => setMobileSidebarOpen(prev => !prev)}
        />

        <main className="p-4 sm:p-6 lg:p-8 flex-1">
          <PageErrorBoundary>
          <Suspense fallback={<PageFallback />}>
          <Routes>
            <Route path="/" element={<StoresBento />} />
            <Route path="/billing" element={<BillingBento />} />
            <Route path="/plans" element={<PlansBento />} />
            <Route path="/categories" element={<CategoriesBento />} />
            <Route path="/product-categories" element={<ProductCategoriesBento />} />
            <Route path="/service-categories" element={<ServiceCategoriesBento />} />
            <Route path="/parameters" element={<ParametersBento />} />
            <Route path="/legal-documents" element={<LegalDocumentsBento />} />
            <Route path="/support" element={<SupportTicketsBento />} />
            <Route path="/staff" element={<StaffBento />} />
            <Route path="/onboarding" element={<OnboardingBento />} />
            <Route path="/plan-requests" element={<PlanRequestsBento />} />
            <Route path="/audit" element={<StoreAuditBento />} />
            <Route path="/activity" element={<ActivityBento />} />
            <Route path="/users" element={<UsersDirectoryBento />} />
            <Route path="/stats" element={<StatsBento />} />
            <Route path="/businesses" element={<BusinessesBento />} />
            <Route path="*" element={<Navigate to="/backoffice" replace />} />
          </Routes>
          </Suspense>
          </PageErrorBoundary>
        </main>
      </div>
    </div>
  );
}

export default function App() {
  return (
    <BrowserRouter>
      <ThemeProvider>
        <ModalProvider>
          <AuthProvider>
            <PageErrorBoundary>
            <Suspense fallback={<PageFallback />}>
            <Routes>
              <Route path="/login" element={<LoginBento />} />
              <Route path="/register" element={<RegisterBento />} />
              <Route path="/verify-email" element={<VerifyEmailBento />} />
              <Route path="/forgot-password" element={<ForgotPasswordBento />} />
              <Route path="/reset-password" element={<ResetPasswordBento />} />
              <Route path="/legal/:slug" element={<LegalPage />} />
              <Route path="/support" element={<SupportPage />} />
              <Route path="/catalogo/:code" element={<BrochurePage />} />
              <Route path="/onboarding/store" element={<StoreOnboardingBento />} />
              <Route path="/backoffice/*" element={<BackofficeProtectedLayout />} />
              <Route path="/*" element={<ProtectedLayout />} />
            </Routes>
            </Suspense>
            </PageErrorBoundary>
          </AuthProvider>
        </ModalProvider>
      </ThemeProvider>
    </BrowserRouter>
  );
}
