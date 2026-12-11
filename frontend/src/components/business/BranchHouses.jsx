import React from 'react';
import { Store } from 'lucide-react';
import { Badge, cx } from '../ui';
import { branchStatusLabel, branchStatusTone } from '../../utils/business';

const AWNING = 'repeating-linear-gradient(90deg, var(--color-primary) 0 12.5%, var(--bg-card) 12.5% 25%)';

/** Techo a dos aguas con chimenea y la insignia del local; se estira a lo ancho de la tarjeta. */
function Roof({ tone }) {
  return (
    <span aria-hidden="true" className="relative block h-16">
      <svg viewBox="0 0 100 40" preserveAspectRatio="none" className={cx('w-full h-full drop-shadow-sm', tone)}>
        <rect x="73" y="5" width="9" height="20" rx="1" fill="currentColor" />
        <path d="M0 40 L50 1 L100 40 Z" fill="currentColor" />
        <path d="M7 40 L50 6.5 L93 40" fill="none" stroke="#fff" strokeOpacity="0.35" strokeWidth="1.5" vectorEffect="non-scaling-stroke" />
      </svg>
      <span className="absolute left-1/2 bottom-1.5 -translate-x-1/2 w-8 h-8 rounded-full bg-card flex items-center justify-center shadow">
        <Store className="w-4 h-4 text-brand" />
      </span>
    </span>
  );
}

/** Fachada: ventanas (encendidas si el local ya opera) y puerta. */
function Facade({ open }) {
  const pane = cx('w-8 h-7 mb-3 rounded-md border-2 border-line-strong grid grid-cols-2 gap-px bg-line-strong overflow-hidden');
  const light = open ? 'bg-amber-200 dark:bg-amber-300/80' : 'bg-page';
  const window = (
    <span className={pane}>
      <span className={light} />
      <span className={light} />
    </span>
  );
  return (
    <span aria-hidden="true" className="flex items-end justify-center gap-4 mt-auto">
      {window}
      <span className="relative w-9 h-12 rounded-t-lg bg-brand/80 group-hover:bg-brand transition-colors">
        <span className="absolute right-1.5 top-1/2 w-1.5 h-1.5 rounded-full bg-white" />
      </span>
      {window}
    </span>
  );
}

/**
 * Las sucursales del negocio como casitas con su nombre. Tocar una la abre como administrador (`onSelect`); la
 * sucursal donde ya estás queda marcada. Mientras se cambia (`switchingTo`) todas quedan bloqueadas.
 */
export default function BranchHouses({ branches, activeStoreId, switchingTo = null, onSelect }) {
  return (
    <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5 gap-4">
      {branches.map((branch) => {
        const isCurrent = branch.storeId === activeStoreId;
        const loading = switchingTo === branch.storeId;
        const pending = branch.status !== 'ACTIVE';
        return (
          <button
            key={branch.storeId}
            type="button"
            aria-current={isCurrent ? 'true' : undefined}
            disabled={switchingTo !== null}
            onClick={() => { if (!isCurrent) onSelect(branch); }}
            className={cx(
              'group flex flex-col text-center rounded-2xl transition-transform duration-200 disabled:opacity-60',
              isCurrent ? 'cursor-default' : 'cursor-pointer motion-safe:hover:-translate-y-1',
            )}
          >
            <Roof tone={pending ? 'text-amber-400' : isCurrent ? 'text-brand' : 'text-brand/55 group-hover:text-brand'} />
            <span
              className={cx(
                'flex-1 flex flex-col mx-[5%] min-h-40 rounded-b-2xl border-x-2 border-b-2 bg-card overflow-hidden shadow-sm group-hover:shadow-lg transition-shadow',
                isCurrent ? 'border-brand shadow-lg shadow-brand/20' : 'border-line',
              )}
            >
              <span aria-hidden="true" className="block h-3 rounded-b-md" style={{ backgroundImage: AWNING }} />
              <span className="flex flex-col items-center gap-1 px-2 pt-2 pb-2 min-w-0">
                <span className="max-w-full text-sm font-black text-ink leading-tight line-clamp-2">{branch.name}</span>
                <span className="text-[10px] font-semibold text-ink-muted">{branch.main ? 'Principal' : 'Sucursal'}</span>
                {loading && <Badge tone="brand">Entrando...</Badge>}
                {!loading && isCurrent && <Badge tone="brand">Aquí estás</Badge>}
                {!loading && !isCurrent && pending && (
                  <Badge tone={branchStatusTone(branch.status)}>{branchStatusLabel(branch.status)}</Badge>
                )}
              </span>
              <Facade open={!pending} />
            </span>
          </button>
        );
      })}
    </div>
  );
}
