import React from 'react';
import { Badge } from '../ui';
import { branchStatusLabel, branchStatusTone } from '../../utils/business';

/** Contorno de casita que se estira con la tarjeta (el trazo no se deforma gracias a `non-scaling-stroke`). */
function HouseOutline({ active }) {
  return (
    <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true" className="absolute inset-0 w-full h-full">
      <path
        d="M1.5 40 L50 3 L98.5 40 V96 Q98.5 98.5 96 98.5 H4 Q1.5 98.5 1.5 96 Z"
        vectorEffect="non-scaling-stroke"
        strokeLinejoin="round"
        strokeWidth={active ? 2.5 : 1.5}
        className={`fill-card transition-colors ${active ? 'stroke-brand' : 'stroke-line group-hover:stroke-brand/60'}`}
      />
    </svg>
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
        return (
          <button
            key={branch.storeId}
            type="button"
            aria-current={isCurrent ? 'true' : undefined}
            disabled={switchingTo !== null}
            onClick={() => { if (!isCurrent) onSelect(branch); }}
            className={`group relative aspect-[5/4] text-center disabled:opacity-60 ${isCurrent ? 'cursor-default' : 'cursor-pointer'}`}
          >
            <HouseOutline active={isCurrent} />
            <span className="absolute inset-x-3 top-[42%] bottom-3 flex flex-col items-center justify-center gap-1 min-w-0">
              <span className="max-w-full text-sm font-black text-ink leading-tight line-clamp-2">{branch.name}</span>
              <span className="text-[10px] font-semibold text-ink-muted">{branch.main ? 'Principal' : 'Sucursal'}</span>
              {loading && <Badge tone="brand">Entrando...</Badge>}
              {!loading && isCurrent && <Badge tone="brand">Aquí estás</Badge>}
              {!loading && !isCurrent && branch.status !== 'ACTIVE' && (
                <Badge tone={branchStatusTone(branch.status)}>{branchStatusLabel(branch.status)}</Badge>
              )}
            </span>
          </button>
        );
      })}
    </div>
  );
}
