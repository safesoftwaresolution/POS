import React from 'react';
import { useSearchParams } from 'react-router-dom';
import { PageHeader, SegmentedControl } from '../../components/ui';
import SubscriptionsTable from '../../components/backoffice/SubscriptionsTable';
import PlanRequestsBento from './PlanRequestsBento';
import PlansBento from './PlansBento';

const TABS = [
  { id: 'subscriptions', label: 'Locales' },
  { id: 'requests', label: 'Historial de solicitudes' },
  { id: 'catalog', label: 'Catálogo de planes' },
];

/** Everything about plans in one section. The tab lives in the address, so it can be linked and reloaded. */
export default function SubscriptionsBento() {
  const [params, setParams] = useSearchParams();
  const requested = params.get('tab');
  const tab = TABS.some((t) => t.id === requested) ? requested : TABS[0].id;

  return (
    <div className="space-y-6">
      <PageHeader title="Planes y suscripciones" subtitle="Plan, vencimiento y solicitudes de cada local" />

      <SegmentedControl options={TABS} value={tab} onChange={(id) => setParams({ tab: id }, { replace: true })} ariaLabel="Secciones de planes" wrap />

      {tab === 'subscriptions' && <SubscriptionsTable />}
      {tab === 'requests' && <PlanRequestsBento embedded initialFilter="ALL" />}
      {tab === 'catalog' && <PlansBento embedded />}
    </div>
  );
}
