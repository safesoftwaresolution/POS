import React from 'react';
import { Store } from 'lucide-react';
import useBusiness from '../../hooks/useBusiness';
import useStoreTemplate from '../../hooks/useStoreTemplate';
import BranchSwitcher from './BranchSwitcher';

/** En qué local se está trabajando, siempre a la vista; el dueño de varias sucursales además cambia desde aquí. */
export default function StoreIdentity() {
  const { business } = useBusiness();
  const { storeName } = useStoreTemplate();

  if (business && business.branches.length > 1) return <BranchSwitcher align="left" />;
  if (!storeName) return null;
  return (
    <div className="flex items-center gap-2.5 h-11 px-3.5 min-w-0 rounded-xl border border-brand/40 bg-brand/10">
      <Store className="w-5 h-5 text-brand shrink-0" />
      <span className="truncate text-sm font-black text-ink" title={storeName}>{storeName}</span>
    </div>
  );
}
