import React, { useState } from 'react';
import { CalendarX2, ChevronDown, ChevronRight } from 'lucide-react';
import { getActivityDayApi, getUserActivityApi } from '../../services/backoffice/activityApi';
import useLoad from '../../hooks/useLoad';
import PageHeader from '../../components/ui/PageHeader';
import Card from '../../components/ui/Card';
import EmptyState from '../../components/ui/EmptyState';
import { isoDaysAgo, money, formatNumber, formatDateTime, paymentLabel } from '../../utils/format';
import { roleLabel } from '../../constants/roles';

const EVENT_LABELS = {
  SALE: 'Venta',
  RETURN: 'Devolución',
  CASH_OPEN: 'Apertura de caja',
  CASH_CLOSE: 'Cierre de caja',
  CASH_IN: 'Ingreso a caja',
  CASH_OUT: 'Salida de caja',
  PURCHASE: 'Compra',
  INVENTORY: 'Movimiento de inventario',
  CREDIT_PAYMENT: 'Abono de fiado',
  INCOME: 'Otro ingreso',
  EXPENSE: 'Gasto',
};

const signedMoney = (value) => `${Number(value) < 0 ? '-' : ''}${money(Math.abs(Number(value)))}`;

const salesText = (count) => `${formatNumber(count)} ${count === 1 ? 'venta' : 'ventas'}`;

function ErrorBox({ message }) {
  return (
    <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-xl text-xs font-bold">
      {message}
    </div>
  );
}

function Timeline({ storeId, userId, date }) {
  const { data, loading, error } = useLoad(
    () => getUserActivityApi(storeId, userId, date),
    [storeId, userId, date],
    { initial: [], autoRefresh: true, errorMessage: 'No se pudo cargar el detalle.' },
  );

  if (error) return <ErrorBox message={error} />;
  if (loading) return <p className="py-3 text-xs font-bold text-ink-muted">Cargando...</p>;

  return (
    <ul className="divide-y divide-line border-l-2 border-line pl-3">
      {data.map((event, index) => (
        <li key={`${event.type}-${event.at}-${index}`} className="py-2 flex items-start justify-between gap-3 text-xs">
          <div className="min-w-0 space-y-0.5">
            <p className="flex flex-wrap items-center gap-x-2">
              <span className="text-ink-muted font-semibold">{formatDateTime(event.at)}</span>
              <span className="font-extrabold text-ink">{EVENT_LABELS[event.type] || event.type}</span>
              {event.reference && <span className="font-bold text-ink-soft">{event.reference}</span>}
            </p>
            {event.detail && <p className="text-ink-soft break-words">{event.detail}</p>}
          </div>
          <div className="text-right whitespace-nowrap">
            {event.amount !== null && <p className="font-extrabold text-ink">{money(event.amount)}</p>}
            {event.paymentMethod && <p className="text-[11px] text-ink-muted">{paymentLabel(event.paymentMethod)}</p>}
            {event.difference !== null && (
              <p className="text-[11px] text-ink-muted">Diferencia: {signedMoney(event.difference)}</p>
            )}
          </div>
        </li>
      ))}
    </ul>
  );
}

function StoreCard({ store, date }) {
  const [open, setOpen] = useState(false);
  const [userId, setUserId] = useState(null);
  const Chevron = open ? ChevronDown : ChevronRight;

  return (
    <Card padded={false} className="p-4">
      <button
        type="button"
        onClick={() => setOpen((value) => !value)}
        aria-expanded={open}
        className="w-full flex items-center justify-between gap-3 text-left cursor-pointer"
      >
        <span className="flex items-center gap-2 min-w-0">
          <Chevron className="w-4 h-4 text-ink-muted shrink-0" />
          <span className="text-sm font-black text-ink truncate">{store.name}</span>
        </span>
        <span className="text-right whitespace-nowrap">
          <span className="block text-sm font-black text-ink">{money(store.salesAmount)}</span>
          <span className="block text-[11px] text-ink-muted">{salesText(store.salesCount)}</span>
        </span>
      </button>

      {open && (
        <ul className="mt-3 border-t border-line divide-y divide-line">
          {store.users.map((user) => (
            <li key={user.userId} className="py-2 space-y-2">
              <button
                type="button"
                onClick={() => setUserId((value) => (value === user.userId ? null : user.userId))}
                aria-expanded={userId === user.userId}
                className="w-full flex items-center justify-between gap-3 text-left cursor-pointer"
              >
                <span className="min-w-0">
                  <span className="block text-xs font-extrabold text-ink truncate">{user.fullName}</span>
                  <span className="block text-[11px] text-ink-muted truncate">
                    {[roleLabel(user.role), user.username, `${formatNumber(user.actions)} movimientos`]
                      .filter(Boolean).join(' · ')}
                  </span>
                </span>
                <span className="text-right whitespace-nowrap">
                  <span className="block text-xs font-extrabold text-ink">{money(user.salesAmount)}</span>
                  <span className="block text-[11px] text-ink-muted">{salesText(user.salesCount)}</span>
                </span>
              </button>
              {userId === user.userId && <Timeline storeId={store.storeId} userId={user.userId} date={date} />}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

export default function ActivityBento() {
  const [date, setDate] = useState(() => isoDaysAgo(0));
  const { data, loading, error } = useLoad(
    () => getActivityDayApi(date),
    [date],
    { autoRefresh: true, errorMessage: 'No se pudo cargar la actividad.' },
  );

  return (
    <div className="space-y-6">
      <PageHeader
        title="Actividad diaria"
        subtitle="Cuánto vendió cada local, quién vendió y qué hizo cada persona"
        actions={(
          <label className="flex items-center gap-2 text-xs font-bold text-ink-soft">
            Fecha
            <input
              type="date"
              value={date}
              max={isoDaysAgo(0)}
              onChange={(e) => e.target.value && setDate(e.target.value)}
              className="px-3 py-2 bg-page border border-line rounded-xl text-xs font-semibold text-ink focus:outline-none focus:border-ink dark:focus:border-brand"
            />
          </label>
        )}
      />

      {error && <ErrorBox message={error} />}

      {loading ? (
        <div className="py-8 text-center text-xs font-bold text-ink-muted">Cargando...</div>
      ) : data && (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            {[
              ['Vendido en el día', money(data.salesAmount)],
              ['Ventas registradas', formatNumber(data.salesCount)],
              ['Devoluciones', money(data.refundsAmount)],
            ].map(([label, value]) => (
              <Card key={label}>
                <p className="text-[10px] font-extrabold uppercase text-ink-muted">{label}</p>
                <p className="text-2xl font-black text-ink">{value}</p>
              </Card>
            ))}
          </div>

          {data.stores.length === 0 ? (
            <EmptyState icon={CalendarX2} title="Sin movimientos ese día" description="Elige otra fecha." />
          ) : (
            <div className="space-y-3">
              {data.stores.map((store) => (
                <StoreCard key={`${date}-${store.storeId}`} store={store} date={date} />
              ))}
            </div>
          )}
        </>
      )}
    </div>
  );
}
