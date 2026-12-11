// Orders the SUPER_ADMIN store list so each branch sits under its main store. `usage` is the plan usage by store id,
// which says which store is the main one of a branch.

/** `[{ store, branches, mainStoreName }]`; a branch whose main store is not in the list stays on its own row. */
export function groupStores(stores, usage) {
  const listed = new Set(stores.map((s) => s.id));
  const branches = new Map();
  const roots = [];
  for (const store of stores) {
    const mainId = usage[store.id]?.mainStoreId;
    if (mainId && listed.has(mainId)) branches.set(mainId, [...(branches.get(mainId) || []), store]);
    else roots.push(store);
  }
  return roots.map((store) => ({
    store,
    branches: branches.get(store.id) || [],
    mainStoreName: usage[store.id]?.mainStoreName || null,
  }));
}
