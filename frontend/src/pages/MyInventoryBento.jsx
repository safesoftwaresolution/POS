import React, { useState } from 'react';
import { AlertCircle, Search, Store } from 'lucide-react';
import useBusiness from '../hooks/useBusiness';
import useLoad from '../hooks/useLoad';
import useDebouncedValue from '../hooks/useDebouncedValue';
import { Button, EmptyState, Input, PageHeader, Select } from '../components/ui';
import Pager from '../components/ui/Pager';
import BranchStockModal from '../components/business/BranchStockModal';
import BranchPriceModal from '../components/business/BranchPriceModal';
import { getBusinessInventoryApi } from '../services/businessApi';
import { formatNumber, money } from '../utils/format';

const PAGE_SIZE = 50;

/** Stock de todas las sucursales del dueño en una sola lista, con búsqueda y filtro por sucursal. */
export default function MyInventoryBento() {
  const { business, loading: businessLoading } = useBusiness();
  const [query, setQuery] = useState('');
  const [storeId, setStoreId] = useState('');
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState(null);
  const [pricing, setPricing] = useState(null);
  const q = useDebouncedValue(query);

  const { data, loading, error, reload } = useLoad(
    () => getBusinessInventoryApi({ q, storeId, page }),
    [q, storeId, page, business?.id],
    { enabled: Boolean(business), errorMessage: 'No se pudo cargar el inventario de tus sucursales.' },
  );

  if (businessLoading) return null;
  if (!business) {
    return (
      <EmptyState
        icon={Store}
        title="Tu local no tiene sucursales"
        description="Esta pantalla aparece cuando la plataforma agrupa varias sucursales bajo tu cuenta."
      />
    );
  }

  const items = data?.items || [];
  // Una sucursal que no opera se puede consultar pero no mover (el servidor también lo rechaza).
  const inactive = new Set(business.branches.filter((b) => b.status && b.status !== 'ACTIVE').map((b) => b.storeId));

  return (
    <div className="space-y-6 pb-12">
      <PageHeader title="Mis inventarios" subtitle={`Stock de todas las sucursales de ${business.name}`} />

      <div className="bento-card hover:transform-none p-4 sm:p-5 grid gap-3 sm:grid-cols-[1fr_16rem]">
        <div className="relative">
          <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-ink-muted" />
          <Input
            aria-label="Buscar producto"
            className="pl-9"
            placeholder="Buscar por nombre o código"
            value={query}
            onChange={(e) => { setQuery(e.target.value); setPage(0); }}
          />
        </div>
        <Select aria-label="Sucursal" value={storeId} onChange={(e) => { setStoreId(e.target.value); setPage(0); }}>
          <option value="">Todas las sucursales</option>
          {business.branches.map((b) => <option key={b.storeId} value={b.storeId}>{b.name}</option>)}
        </Select>
      </div>

      {error && (
        <div className="p-3 bg-red-50 dark:bg-red-950/30 text-red-600 dark:text-red-400 border border-red-200 dark:border-red-800/40 rounded-xl text-xs font-bold flex items-center gap-2">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {loading && !data ? (
        <div className="py-16 text-center text-xs font-bold text-ink-muted">Cargando...</div>
      ) : (
        <div className="bento-card hover:transform-none overflow-hidden">
          <div className="p-4 md:p-0 md:overflow-x-auto">
            <table className="table-cards w-full text-xs">
              <thead>
                <tr className="text-left text-[10px] font-extrabold uppercase tracking-wider text-ink-muted border-b border-line">
                  <th className="px-6 py-3">Producto</th>
                  <th className="px-3 py-3">Sucursal</th>
                  <th className="px-3 py-3 text-right">Stock</th>
                  <th className="px-3 py-3 text-right">Precio</th>
                  <th className="px-6 py-3" />
                </tr>
              </thead>
              <tbody>
                {items.map((p) => (
                  <tr key={p.productId} className="border-b border-line last:border-b-0">
                    <td data-label="" className="px-6 py-3">
                      <div>
                        <div className="font-bold text-ink">{p.name}</div>
                        <div className="text-[10px] font-mono text-ink-muted">{p.internalCode}</div>
                      </div>
                    </td>
                    <td data-label="Sucursal" className="px-3 py-3 font-semibold text-ink-soft">{p.storeName}</td>
                    <td data-label="Stock" className="px-3 py-3 text-right font-black tabular-nums">
                      {p.quantityAvailable <= p.minStock
                        ? <span className="text-amber-600 dark:text-amber-400">{`${formatNumber(p.quantityAvailable)} · bajo`}</span>
                        : formatNumber(p.quantityAvailable)}
                    </td>
                    <td data-label="Precio" className="px-3 py-3 text-right font-semibold tabular-nums">{money(p.salePrice)}</td>
                    <td data-label="Acciones" className="px-6 py-3 text-right whitespace-nowrap">
                      <div className="inline-flex gap-2">
                        <Button variant="outline" size="sm" disabled={inactive.has(p.storeId)} onClick={() => setPricing(p)}>
                          Precio
                        </Button>
                        <Button variant="outline" size="sm" disabled={inactive.has(p.storeId)} onClick={() => setEditing(p)}>
                          Ajustar
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {items.length === 0 && !error && (
            <p className="py-12 text-center text-xs font-semibold text-ink-muted">No hay productos que coincidan.</p>
          )}
          <div className="px-6 pb-4">
            <Pager page={page} totalPages={Math.ceil((data?.total || 0) / PAGE_SIZE)} totalElements={data?.total || 0} onChange={setPage} />
          </div>
        </div>
      )}

      {editing && (
        <BranchStockModal
          item={editing}
          onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); reload(); }}
        />
      )}

      {pricing && (
        <BranchPriceModal
          item={pricing}
          onClose={() => setPricing(null)}
          onSaved={() => { setPricing(null); reload(); }}
        />
      )}
    </div>
  );
}
